package tn.tukhnanutha.interventions.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.interventions.depot.InterventionRepository;
import tn.tukhnanutha.interventions.depot.EvenementEquipementRepository;
import tn.tukhnanutha.interventions.domaine.EvenementEquipement;
import tn.tukhnanutha.interventions.domaine.ActionEquipement;
import tn.tukhnanutha.interventions.domaine.Intervention;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.EtatSuiviEquipement;
import tn.tukhnanutha.interventions.domaine.NatureIntervention;
import tn.tukhnanutha.interventions.domaine.OperationRefuseeException;
import tn.tukhnanutha.interventions.domaine.PerimetreInterventions;
import tn.tukhnanutha.interventions.domaine.Priorite;
import tn.tukhnanutha.interventions.domaine.PieceRemplacee;
import tn.tukhnanutha.interventions.domaine.ResultatControle;
import tn.tukhnanutha.interventions.domaine.StatutIntervention;
import tn.tukhnanutha.interventions.domaine.StatutParc;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement;
import tn.tukhnanutha.interventions.InterventionsProperties;
import tn.tukhnanutha.interventions.dto.EquipementDto;
import tn.tukhnanutha.interventions.dto.InterventionDto;
import tn.tukhnanutha.interventions.dto.HistoriqueEquipementDto;
import tn.tukhnanutha.interventions.dto.NouvelleIntervention;
import tn.tukhnanutha.interventions.kafka.EvenementParc;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.referentiel.Referentiels.Technicien;
import tn.tukhnanutha.interventions.service.RelaisInterventions.InterventionModifiee;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Cycle de vie des interventions (BF7). Chaque création ou changement lève un événement publié sur Kafka
 * après le commit (RelaisInterventions) : le service Alertes et le simulateur réagissent à la fin d'une intervention.
 */
@Service
public class InterventionService {

    private static final Logger log = LoggerFactory.getLogger(InterventionService.class);
    /** v0.1 : liste filtrée en mémoire sur les interventions les plus récentes. */
    private static final int LIMITE_LISTE = 500;

    private static final Set<StatutIntervention> OUVERTES = EnumSet.of(StatutIntervention.PLANIFIEE, StatutIntervention.EN_COURS);

    private final InterventionRepository depot;
    private final EvenementEquipementRepository depotEquipements;
    private final InterventionsProperties proprietes;
    private final RegistreParc registre;
    private final Referentiels referentiels;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    private final StockService stock;

    public InterventionService(InterventionRepository depot, EvenementEquipementRepository depotEquipements,
                               InterventionsProperties proprietes, RegistreParc registre, Referentiels referentiels,
                               ApplicationEventPublisher evenements, Clock horloge, StockService stock) {
        this.depot = depot;
        this.depotEquipements = depotEquipements;
        this.proprietes = proprietes;
        this.registre = registre;
        this.referentiels = referentiels;
        this.evenements = evenements;
        this.horloge = horloge;
        this.stock = stock;
    }

    /**
     * @param createur identifiant Keycloak de l'auteur
     * @param jeton    jeton de l'utilisateur, pour vérifier technicien, alerte et commande chez leurs services
     */
    @Transactional
    public InterventionDto creer(NouvelleIntervention d, String createur, String jeton) {
        String code = d.porteurCode().trim().toUpperCase(Locale.ROOT);
        verifierPorteur(code, jeton);
        if (d.datePrevue().isBefore(aujourdhui())) {
            throw new OperationRefuseeException("La date prévue ne peut pas être dans le passé");
        }
        verifierTypeIntervention(d, code, jeton);
        Intervention intervention = new Intervention(code, d.titre().trim(), vide(d.description()), d.priorite(),
                d.datePrevue(), createur, horloge.instant(), d.nature(), d.domainesControle(), d.remplacementPlanifie());
        if (d.remplacementPlanifie()) verifierPlanRemplacement(d, code);
        if (d.alerteId() != null) {
            var alerte = referentiels.alerte(d.alerteId(), jeton)
                    .orElseThrow(() -> new OperationRefuseeException("Alerte #" + d.alerteId() + " introuvable"));
            if (!code.equals(alerte.porteurCode())) {
                throw new OperationRefuseeException("L'alerte #" + alerte.id() + " concerne " + alerte.porteurCode()
                        + ", pas " + code);
            }
            intervention.lierAlerte(alerte.id(), alerte.metrique());
        }
        if (d.incidentId() != null) {
            intervention.lierIncident(d.incidentId());
        }
        if (d.commandeId() != null) {
            var commande = referentiels.commande(d.commandeId(), jeton)
                    .orElseThrow(() -> new OperationRefuseeException("Commande #" + d.commandeId() + " introuvable"));
            if (!code.equals(commande.porteurCode())) {
                throw new OperationRefuseeException("La commande #" + commande.id() + " concerne "
                        + commande.porteurCode() + ", pas " + code);
            }
            intervention.lierCommande(commande.id());
        }
        if (d.technicien() != null && !d.technicien().isBlank()) {
            Technicien t = technicien(d.technicien(), jeton);
            intervention.assigner(t.identifiant(), t.nom());
        }
        Intervention creee = depot.save(intervention);
        log.info("Intervention {} créée sur {} par {} ({}, technicien {})", creee.getId(), code, createur,
                creee.getPriorite(), creee.getTechnicien());
        return publier(creee);
    }

    @Transactional
    public InterventionDto assigner(Long id, String technicien, String acteur, String jeton,
                                    PerimetreInterventions perimetre) {
        Intervention i = charger(id, perimetre);
        Technicien t = technicien(technicien, jeton);
        i.assigner(t.identifiant(), t.nom());
        log.info("Intervention {} assignée à {} par {}", id, t.identifiant(), acteur);
        return publier(i);
    }

    @Transactional
    public InterventionDto demarrer(Long id, String technicien, PerimetreInterventions perimetre) {
        Intervention i = charger(id, perimetre);
        i.demarrer(technicien, horloge.instant());
        log.info("Intervention {} sur {} démarrée par {}", id, i.getPorteurCode(), technicien);
        return publier(i);
    }

    /** Ce que le technicien déclare en terminant : rapport, résultat par domaine contrôlé, pièces posées. */
    public record FinIntervention(String technicien, String rapport, Map<DomaineControle, ResultatControle> resultats,
                                  Map<DomaineControle, PieceRemplacee> pieces,
                                  List<tn.tukhnanutha.interventions.dto.StockDto.PieceUtilisee> piecesUtilisees) {
        public FinIntervention {
            resultats = resultats == null ? Map.of() : resultats;
            pieces = pieces == null ? Map.of() : pieces;
            piecesUtilisees = piecesUtilisees == null ? List.of() : piecesUtilisees;
        }

        /** Fin sans pièce de rechange consommée (comportement d'avant le stock). */
        public FinIntervention(String technicien, String rapport, Map<DomaineControle, ResultatControle> resultats,
                               Map<DomaineControle, PieceRemplacee> pieces) {
            this(technicien, rapport, resultats, pieces, List.of());
        }
    }

    /**
     * Termine l'intervention. Chaque pièce posée est inscrite au journal d'équipement avec le même instant que la fin
     * du contrôle (c'est ce qui sépare « avant » et « après » la pose dans le suivi).
     */
    @Transactional
    public InterventionDto terminer(Long id, FinIntervention fin, PerimetreInterventions perimetre) {
        Intervention i = charger(id, perimetre);
        Instant maintenant = horloge.instant();
        i.terminer(fin.technicien(), fin.rapport(), fin.resultats(), fin.pieces(), maintenant);
        // Même transaction : un stock insuffisant ou une pièce inconnue (409) annule aussi la fin de l'intervention.
        stock.sortirPourIntervention(i.getId(), fin.piecesUtilisees(), fin.technicien(), maintenant);
        i.getPiecesRemplacees().forEach((domaine, piece) -> {
            var precedente = depotEquipements.findFirstByPorteurCodeAndDomaineOrderByDateEvenementDescIdDesc(
                    i.getPorteurCode(), domaine).orElse(null);
            depotEquipements.save(new EvenementEquipement(i.getPorteurCode(), domaine, ActionEquipement.REMPLACEMENT,
                    piece.getReference(), piece.getNumeroSerie(), precedente == null ? null : precedente.getReference(),
                    precedente == null ? null : precedente.getNumeroSerie(), maintenant, i.getId(), fin.technicien()));
        });
        log.info("Intervention {} sur {} terminée par {}", id, i.getPorteurCode(), fin.technicien());
        return publier(i);
    }

    @Transactional
    public InterventionDto annuler(Long id, String motif, String acteur, PerimetreInterventions perimetre) {
        Intervention i = charger(id, perimetre);
        i.annuler(motif, horloge.instant());
        log.info("Intervention {} annulée par {} : {}", id, acteur, i.getMotifAnnulation());
        return publier(i);
    }

    /**
     * Met à jour le registre. Un Porteur retiré voit ses interventions ouvertes annulées ; seules celles créées avant
     * l'événement sont concernées, pour qu'une relecture du topic au démarrage n'annule rien de plus récent.
     */
    @Transactional
    public void appliquerEvenementParc(EvenementParc e) {
        if (e.estUneSuppression()) {
            registre.oublier(e.porteurCode());
            return;
        }
        if (e.porteur() == null || e.porteur().statut() == null) {
            return;
        }
        registre.enregistrer(e.porteurCode(), e.porteur().statut());
        if (e.porteur().statut() == StatutParc.RETIRE) {
            Instant limite = e.horodatage() != null ? e.horodatage() : horloge.instant();
            for (Intervention i : depot.findByPorteurCodeAndStatutInAndCreeLeBefore(e.porteurCode(),
                    EnumSet.of(StatutIntervention.PLANIFIEE, StatutIntervention.EN_COURS), limite)) {
                i.annuler("Porteur retiré du parc", horloge.instant());
                log.info("Intervention {} annulée : Porteur {} retiré du parc", i.getId(), e.porteurCode());
                publier(i);
            }
        }
    }

    /** Les plus récentes d'abord, dans le périmètre de l'utilisateur ; chaque filtre est facultatif. */
    @Transactional(readOnly = true)
    public List<InterventionDto> lister(StatutIntervention statut, String technicien, Priorite priorite, String porteur,
                                        LocalDate datePrevue, PerimetreInterventions perimetre) {
        String code = porteur == null || porteur.isBlank() ? null : porteur.trim().toUpperCase(Locale.ROOT);
        // Avec une date prévue, lecture directe de ce jour : la fenêtre des 500 plus récentes ne le tronque pas.
        List<Intervention> source = datePrevue != null
                ? depot.findByDatePrevueOrderByCreeLeDescIdDesc(datePrevue)
                : depot.findAllByOrderByCreeLeDescIdDesc(PageRequest.of(0, LIMITE_LISTE));
        return source.stream()
                .filter(perimetre::inclut)
                .filter(i -> statut == null || i.getStatut() == statut)
                .filter(i -> priorite == null || i.getPriorite() == priorite)
                .filter(i -> technicien == null || technicien.isBlank() || technicien.equals(i.getTechnicien()))
                .filter(i -> code == null || code.equals(i.getPorteurCode()))
                .map(InterventionDto::depuis)
                .toList();
    }

    @Transactional(readOnly = true)
    public InterventionDto trouver(Long id, PerimetreInterventions perimetre) {
        return InterventionDto.depuis(charger(id, perimetre));
    }

    /**
     * Suivi des équipements (Porteur + domaine) dans le périmètre de l'utilisateur. Trois lectures en base, quel que
     * soit le nombre d'équipements : contrôles préventifs terminés, remplacements ouverts, journal d'équipement.
     * Le calcul lui-même est dans {@link SuiviEquipement}.
     */
    @Transactional(readOnly = true)
    public List<HistoriqueEquipementDto> historiqueEquipements(String porteur, PerimetreInterventions perimetre) {
        String code = porteur == null || porteur.isBlank() ? null : porteur.trim().toUpperCase(Locale.ROOT);
        List<Intervention> terminees = code == null
                ? depot.findByNatureAndStatut(NatureIntervention.PREVENTIVE, StatutIntervention.TERMINEE)
                : depot.findByPorteurCodeAndNatureAndStatut(code, NatureIntervention.PREVENTIVE, StatutIntervention.TERMINEE);
        List<Intervention> ouvertes = code == null
                ? depot.findByRemplacementPlanifieAndStatutIn(Boolean.TRUE, OUVERTES)
                : depot.findByPorteurCodeAndRemplacementPlanifieAndStatutIn(code, Boolean.TRUE, OUVERTES);
        List<EvenementEquipement> journal = code == null
                ? depotEquipements.findAllByOrderByDateEvenementDescIdDesc()
                : depotEquipements.findByPorteurCodeOrderByDateEvenementDescIdDesc(code);

        var controles = new java.util.ArrayList<SuiviEquipement.Controle>();
        for (Intervention i : terminees) {
            if (!perimetre.inclut(i)) continue;
            i.getResultatsControle().forEach((domaine, resultat) -> controles.add(new SuiviEquipement.Controle(
                    i.getPorteurCode(), domaine, i.getId(), i.getDateFin(), resultat, i.getRapport(),
                    i.getPiecesRemplacees().get(domaine))));
        }
        var remplacements = new java.util.ArrayList<SuiviEquipement.RemplacementOuvert>();
        for (Intervention i : ouvertes) {
            if (!perimetre.inclut(i)) continue;
            for (DomaineControle domaine : i.getDomainesControle()) {
                remplacements.add(new SuiviEquipement.RemplacementOuvert(i.getPorteurCode(), domaine, i.getId(),
                        i.getStatut() == StatutIntervention.EN_COURS));
            }
        }
        // Un technicien voit l'équipement de ses contrôles ; un responsable de filiale ceux de ses domaines.
        Set<String> visibles = new java.util.HashSet<>();
        controles.forEach(c -> visibles.add(c.porteurCode() + "|" + c.domaine()));
        remplacements.forEach(r -> visibles.add(r.porteurCode() + "|" + r.domaine()));
        var poses = journal.stream()
                .filter(e -> perimetre.tout() || (perimetre.technicien() != null
                        ? visibles.contains(e.getPorteurCode() + "|" + e.getDomaine()) : perimetre.inclutDomaine(e.getDomaine())))
                .map(e -> new SuiviEquipement.Pose(e.getPorteurCode(), e.getDomaine(), e.getAction(), e.getReference(),
                        e.getNumeroSerie(), e.getReferencePrecedente(), e.getSeriePrecedente(), e.getDateEvenement(),
                        e.getInterventionId(), e.getActeur()))
                .toList();
        return SuiviEquipement.calculer(new SuiviEquipement.Donnees(poses, controles, remplacements), seuils()).stream()
                .map(HistoriqueEquipementDto::depuis).toList();
    }

    /** « Aujourd'hui » pour les dates prévues : le fuseau configuré (Africa/Tunis), pas celui du serveur. */
    private LocalDate aujourdhui() {
        return LocalDate.ofInstant(horloge.instant(), proprietes.fuseau());
    }

    private SuiviEquipement.Seuils seuils() {
        return proprietes.equipements().seuils();
    }

    private void verifierPlanRemplacement(NouvelleIntervention d, String code) {
        if (d.nature() != NatureIntervention.PREVENTIVE || d.domainesControle().size() != 1
                || d.alerteId() != null || d.commandeId() != null || d.incidentId() != null) {
            throw new OperationRefuseeException("Un remplacement planifié doit être un contrôle préventif lié à un seul domaine");
        }
        DomaineControle domaine = d.domainesControle().iterator().next();
        var historique = historiqueEquipements(code, PerimetreInterventions.TOUT).stream()
                .filter(e -> e.domaine() == domaine).findFirst()
                .orElseThrow(() -> new OperationRefuseeException("Aucun équipement suivi pour ce domaine"));
        if (!historique.remplacementRecommande()) {
            throw new OperationRefuseeException("Aucune recommandation de remplacement active pour cet équipement");
        }
        if (historique.etatSuivi() == EtatSuiviEquipement.PLANIFIEE || historique.etatSuivi() == EtatSuiviEquipement.EN_COURS) {
            throw new OperationRefuseeException("Un remplacement est déjà planifié pour cet équipement");
        }
    }

    /**
     * Inventaire initial d'un équipement. Une seule installation initiale par (Porteur, domaine) : vérifiée ici pour
     * un message clair, et garantie par la contrainte unique de la base si deux demandes arrivent en même temps.
     */
    @Transactional
    public EquipementDto installerEquipement(String porteur, DomaineControle domaine, String reference,
                                             String numeroSerie, String acteur, String jeton) {
        String code = porteur.trim().toUpperCase(Locale.ROOT);
        verifierPorteur(code, jeton);
        if (domaine == null) throw new OperationRefuseeException("Le domaine de l'équipement est obligatoire");
        verifierDomaineSuivi(domaine);
        String dejaInventorie = "Un équipement de ce domaine est déjà inventorié sur " + code
                + " ; un changement doit être enregistré par une intervention de remplacement";
        if (depotEquipements.existsByPorteurCodeAndDomaine(code, domaine)) {
            throw new OperationRefuseeException(dejaInventorie);
        }
        PieceRemplacee piece = new PieceRemplacee(reference, numeroSerie);
        try {
            return EquipementDto.depuis(depotEquipements.saveAndFlush(new EvenementEquipement(code, domaine,
                    ActionEquipement.INSTALLATION_INITIALE, piece.getReference(), piece.getNumeroSerie(), null, null,
                    horloge.instant(), null, acteur)));
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new OperationRefuseeException(dejaInventorie);
        }
    }

    private void verifierDomaineSuivi(DomaineControle domaine) {
        if (!proprietes.equipements().domaines().contains(domaine)) {
            throw new OperationRefuseeException("Le domaine " + domaine + " n'est pas suivi sur cette plateforme (domaines : "
                    + proprietes.equipements().domaines() + ")");
        }
    }

    /**
     * Le registre (topic « parc ») fait office de cache : un Porteur qui n'y figure pas (topic sans son historique,
     * relecture en cours) est demandé au service Parc, qui fait foi, puis ajouté au registre.
     */
    private void verifierPorteur(String code, String jeton) {
        StatutParc statut = registre.statut(code).or(() -> referentiels.porteur(code, jeton)
                        .map(fiche -> {
                            registre.enregistrer(code, fiche.statut());
                            return fiche.statut();
                        }))
                .orElseThrow(() -> new OperationRefuseeException("Porteur " + code + " inconnu du parc"));
        if (statut == StatutParc.RETIRE) {
            throw new OperationRefuseeException("Le Porteur " + code + " est retiré du parc : pas d'intervention possible");
        }
    }

    private void verifierTypeIntervention(NouvelleIntervention demande, String code, String jeton) {
        if (demande.nature() == NatureIntervention.CORRECTIVE) {
            if (!demande.domainesControle().isEmpty()) {
                throw new OperationRefuseeException("Les domaines sont réservés aux contrôles préventifs");
            }
            return;
        }
        if (demande.commandeId() != null || (demande.alerteId() == null && demande.incidentId() != null)) {
            throw new OperationRefuseeException("Un contrôle préventif se planifie sans commande corrective ; "
                    + "un incident n'est accepté qu'avec l'alerte préventive (IA) dont il vient");
        }
        if (demande.alerteId() != null) {
            boolean preventive = referentiels.alerte(demande.alerteId(), jeton).map(Referentiels.AlerteLiee::preventive).orElse(false);
            if (!preventive) {
                throw new OperationRefuseeException("Un contrôle préventif ne peut se lier qu'à une alerte préventive (IA)");
            }
        }
        demande.domainesControle().forEach(this::verifierDomaineSuivi);
        if (demande.domainesControle().contains(DomaineControle.ECRAN)) {
            String type = referentiels.porteur(code, jeton).map(Referentiels.FicheParc::type).orElse(null);
            if ("D".equalsIgnoreCase(type)) {
                throw new OperationRefuseeException("Le Porteur de type D ne possède pas d'écran à contrôler");
            }
        }
    }

    private Technicien technicien(String identifiant, String jeton) {
        String login = identifiant.trim().toLowerCase(Locale.ROOT);
        return referentiels.techniciens(jeton).stream()
                .filter(t -> t.identifiant().equals(login))
                .findFirst()
                .orElseThrow(() -> new OperationRefuseeException(login + " n'est pas un technicien actif"));
    }

    /** Une intervention hors périmètre est traitée comme inexistante. */
    private Intervention charger(Long id, PerimetreInterventions perimetre) {
        return depot.findById(id).filter(perimetre::inclut).orElseThrow(() -> new InterventionIntrouvableException(id));
    }

    private InterventionDto publier(Intervention i) {
        InterventionDto dto = InterventionDto.depuis(i);
        evenements.publishEvent(new InterventionModifiee(dto));
        return dto;
    }

    private static String vide(String texte) {
        return texte == null || texte.isBlank() ? null : texte.trim();
    }
}
