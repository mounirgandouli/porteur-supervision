package tn.tukhnanutha.telemetrie.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.MesureRepository;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.domaine.EvaluateurStatut;
import tn.tukhnanutha.telemetrie.domaine.Mesure;
import tn.tukhnanutha.telemetrie.domaine.Porteur;
import tn.tukhnanutha.telemetrie.domaine.AlerteActive;
import tn.tukhnanutha.telemetrie.domaine.PerimetreRaisons;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.StatutPorteur;
import tn.tukhnanutha.telemetrie.dto.MesureDto;
import tn.tukhnanutha.telemetrie.dto.PorteurDto;
import tn.tukhnanutha.telemetrie.dto.StatistiquesDto;
import tn.tukhnanutha.telemetrie.diffusion.ChangementStatut;
import tn.tukhnanutha.telemetrie.diffusion.MesureDiffusee;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import tn.tukhnanutha.telemetrie.parc.EvenementParc;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class TelemetrieService {

    private static final Logger log = LoggerFactory.getLogger(TelemetrieService.class);
    private static final int LIMITE_MAX_MESURES = 500;
    /** Un Porteur rejeté émet toutes les 5 s : on ne le journalise qu'une fois par minute. */
    private static final Duration INTERVALLE_JOURNAL_REJETS = Duration.ofMinutes(1);

    private final PorteurRepository porteurs;
    private final MesureRepository mesures;
    private final EvaluateurStatut evaluateur;
    private final SupervisionProperties proprietes;
    private final Clock horloge;
    private final ApplicationEventPublisher evenements;
    private final AlerteActiveRepository alertesActives;
    /** demo.enabled=false : les pannes simulées ne sont ni stockées ni montrées. */
    @org.springframework.beans.factory.annotation.Value("${demo.enabled:true}")
    private boolean demoActive = true;
    private final Map<String, Instant> derniersRejetsJournalises = new ConcurrentHashMap<>();

    public TelemetrieService(PorteurRepository porteurs, MesureRepository mesures, EvaluateurStatut evaluateur,
                             SupervisionProperties proprietes, Clock horloge, ApplicationEventPublisher evenements,
                             AlerteActiveRepository alertesActives) {
        this.porteurs = porteurs;
        this.mesures = mesures;
        this.evaluateur = evaluateur;
        this.proprietes = proprietes;
        this.horloge = horloge;
        this.evenements = evenements;
        this.alertesActives = alertesActives;
    }

    /**
     * Enregistre une mesure reçue et met à jour l'état du Porteur.
     *
     * @return false si la mesure est rejetée (Porteur non enregistré dans le parc, ou retiré)
     */
    @Transactional
    public boolean enregistrer(TelemetrieMessage msg) {
        if (msg.porteurCode() == null || msg.porteurCode().isBlank()) {
            throw new IllegalArgumentException("Message sans code de Porteur");
        }
        Instant recueA = horloge.instant();
        Porteur porteur = porteurs.findById(msg.porteurCode()).orElse(null);
        if (porteur == null || !porteur.accepteLaTelemetrie()) {
            boolean inconnu = porteur == null || porteur.getStatutParc() == null;
            journaliserRejet(msg.porteurCode(), inconnu ? "non enregistré dans le parc" : "retiré du parc", recueA);
            return false;
        }
        Instant horodatage = msg.horodatage() != null ? msg.horodatage() : recueA;

        Mesure mesure = new Mesure(msg.porteurCode(), horodatage, msg.batteriePct(), msg.productionSolaireW(),
                msg.productionEolienneW(), msg.consommationW(), msg.utilisateursWifi(), msg.debitMbps(),
                msg.ecranActif(), msg.temperatureC(), msg.humiditePct(), msg.ventKmh());
        mesures.save(mesure);

        StatutPorteur ancienStatut = porteur.getStatut();
        // Le statut suit les alertes actives (règles du service Alertes) : un Porteur qui revient
        // de HORS_LIGNE retrouve EN_SERVICE ou DEGRADE selon ses alertes en cours.
        var evaluation = evaluateur.evaluer(alertesActives.findByPorteurCode(porteur.getCode()),
                porteur.getStatutParc() == StatutParc.EN_MAINTENANCE);
        porteur.appliquerMesure(mesure, msg.heureSimulee(), evaluation, recueA);
        if (demoActive && msg.pannesSimulees() != null) {
            porteur.noterPannesSimulees(msg.pannesSimulees());
        }
        porteur.noterReglages(msg.modeEconomie(), msg.contenuEcran());
        if (porteur.getStatutParc() == StatutParc.PLANIFIE) {
            porteur.marquerEnService();
            log.info("{} : premier message reçu, PLANIFIE -> EN_SERVICE", porteur.getCode());
            evenements.publishEvent(EvenementParc.premiereConnexion(porteur.getCode(), recueA));
        }
        porteurs.save(porteur);

        // Diffusés après le commit (RelaisSupervision), vers le service Alertes.
        evenements.publishEvent(MesureDiffusee.depuis(mesure, porteur, msg.heureSimulee(), recueA));
        if (ancienStatut != evaluation.statut()) {
            log.info("{} : {} -> {} {}", porteur.getCode(), ancienStatut, evaluation.statut(), evaluation.raisons());
            evenements.publishEvent(new ChangementStatut(porteur.getCode(), ancienStatut, evaluation.statut(),
                    evaluation.raisons(), recueA));
        }
        return true;
    }

    private void journaliserRejet(String code, String raison, Instant maintenant) {
        Instant dernier = derniersRejetsJournalises.get(code);
        if (dernier == null || !dernier.plus(INTERVALLE_JOURNAL_REJETS).isAfter(maintenant)) {
            derniersRejetsJournalises.put(code, maintenant);
            log.warn("Télémétrie rejetée pour {} : {}", code, raison);
        } else {
            log.debug("Télémétrie rejetée pour {} : {}", code, raison);
        }
    }

    /** Vérifie régulièrement les Porteurs silencieux et les passe HORS_LIGNE. */
    @Scheduled(fixedDelayString = "${supervision.verification-hors-ligne-ms:5000}")
    @Transactional
    public void detecterHorsLigne() {
        Instant maintenant = horloge.instant();
        Instant limite = maintenant.minus(proprietes.delaiHorsLigne());
        for (Porteur p : porteurs.findByStatutNotAndDerniereMesureAtBefore(StatutPorteur.HORS_LIGNE, limite)) {
            if (evaluateur.estHorsLigne(p.getDerniereMesureAt(), maintenant, proprietes.delaiHorsLigne())) {
                StatutPorteur ancienStatut = p.getStatut();
                p.passerHorsLigne("Aucun signal depuis plus de %d s".formatted(proprietes.delaiHorsLigne().toSeconds()));
                log.warn("{} : HORS_LIGNE", p.getCode());
                evenements.publishEvent(new ChangementStatut(p.getCode(), ancienStatut, StatutPorteur.HORS_LIGNE,
                        p.listeRaisons(), maintenant));
            }
        }
    }

    /** @param perimetre raisons visibles : un responsable de filiale ne voit que celles de sa filiale */
    @Transactional(readOnly = true)
    public List<PorteurDto> lister(PerimetreRaisons perimetre) {
        List<Porteur> liste = supervises();
        if (perimetre.estComplet()) {
            return liste.stream().map(p -> masquerPannes(PorteurDto.depuis(p), perimetre)).toList();
        }
        Map<String, List<AlerteActive>> parPorteur = alertesActives
                .findByPorteurCodeIn(liste.stream().map(Porteur::getCode).toList()).stream()
                .collect(Collectors.groupingBy(AlerteActive::getPorteurCode));
        return liste.stream()
                .map(p -> masquerPannes(PorteurDto.depuis(p, perimetre.filtrer(p.getStatut(), p.listeRaisons(),
                        parPorteur.getOrDefault(p.getCode(), List.of()))), perimetre))
                .toList();
    }

    /** Les Porteurs planifiés jamais connectés et les Porteurs retirés n'apparaissent pas dans la supervision. */
    private List<Porteur> supervises() {
        return porteurs.findByDerniereMesureAtIsNotNullAndStatutParcNotOrderByCodeAsc(StatutParc.RETIRE);
    }

    @Transactional(readOnly = true)
    public PorteurDto trouver(String code, PerimetreRaisons perimetre) {
        // Un Porteur seulement connu du registre (jamais émis) n'a pas d'état à montrer : 404 comme un inconnu.
        Porteur porteur = porteurs.findById(code)
                .filter(p -> p.getDerniereMesureAt() != null)
                .orElseThrow(() -> new PorteurIntrouvableException(code));
        if (perimetre.estComplet()) {
            return masquerPannes(PorteurDto.depuis(porteur), perimetre);
        }
        return masquerPannes(PorteurDto.depuis(porteur, perimetre.filtrer(porteur.getStatut(), porteur.listeRaisons(),
                alertesActives.findByPorteurCode(code))), perimetre);
    }

    /**
     * Les pannes simulées sont un outil de démonstration : montrées seulement aux rôles à périmètre complet
     * (pas aux responsables de filiale) et seulement si la démonstration est activée.
     */
    private PorteurDto masquerPannes(PorteurDto dto, PerimetreRaisons perimetre) {
        return demoActive && perimetre.estComplet() ? dto : dto.sansPannesSimulees();
    }

    /** Dernières mesures d'un Porteur, de la plus ancienne à la plus récente (prêtes pour un graphique). */
    @Transactional(readOnly = true)
    public List<MesureDto> dernieresMesures(String code, int limite) {
        if (!porteurs.existsById(code)) {
            throw new PorteurIntrouvableException(code);
        }
        int taille = Math.max(1, Math.min(limite, LIMITE_MAX_MESURES));
        List<MesureDto> resultat = new ArrayList<>(
                mesures.findByPorteurCodeOrderByHorodatageDesc(code, PageRequest.of(0, taille))
                        .stream().map(MesureDto::depuis).toList());
        Collections.reverse(resultat);
        return resultat;
    }

    @Transactional(readOnly = true)
    public StatistiquesDto statistiques() {
        List<Porteur> tous = supervises();
        // Un Porteur en maintenance est compté à part : son silence ou ses défauts sont attendus.
        List<Porteur> surveilles = tous.stream().filter(p -> p.getStatutParc() != StatutParc.EN_MAINTENANCE).toList();
        long enMaintenance = tous.size() - surveilles.size();
        long enService = surveilles.stream().filter(p -> p.getStatut() == StatutPorteur.EN_SERVICE).count();
        long degrades = surveilles.stream().filter(p -> p.getStatut() == StatutPorteur.DEGRADE).count();
        long horsLigne = surveilles.stream().filter(p -> p.getStatut() == StatutPorteur.HORS_LIGNE).count();
        List<Porteur> joignables = tous.stream().filter(p -> p.getStatut() != StatutPorteur.HORS_LIGNE).toList();
        long utilisateurs = joignables.stream().mapToLong(Porteur::getUtilisateursWifi).sum();
        double batterieMoyenne = tous.stream().mapToDouble(Porteur::getBatteriePct).average().orElse(0);
        double production = joignables.stream().mapToDouble(Porteur::getProductionW).sum();
        double consommation = joignables.stream().mapToDouble(Porteur::getConsommationW).sum();
        // L'heure simulée la plus récente reçue (null si aucun message ne la porte).
        String heureSimulee = tous.stream()
                .filter(p -> p.getHeureSimulee() != null && p.getDerniereMesureAt() != null)
                .max(Comparator.comparing(Porteur::getDerniereMesureAt))
                .map(Porteur::getHeureSimulee)
                .orElse(null);
        return new StatistiquesDto(tous.size(), enService, degrades, horsLigne, enMaintenance, utilisateurs,
                Math.round(batterieMoyenne * 10) / 10.0, Math.round(production), Math.round(consommation),
                heureSimulee);
    }
}
