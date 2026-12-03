package tn.tukhnanutha.rapports.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.rapports.RapportsProperties;
import tn.tukhnanutha.rapports.domaine.CalculAlertes;
import tn.tukhnanutha.rapports.domaine.CalculAudience;
import tn.tukhnanutha.rapports.domaine.CalculCommandes;
import tn.tukhnanutha.rapports.domaine.CalculDisponibilite;
import tn.tukhnanutha.rapports.domaine.CalculDisponibilite.Durees;
import tn.tukhnanutha.rapports.domaine.CalculEnergie;
import tn.tukhnanutha.rapports.domaine.CalculIncidents;
import tn.tukhnanutha.rapports.domaine.CalculInterventions;
import tn.tukhnanutha.rapports.domaine.CalculPredictions;
import tn.tukhnanutha.rapports.domaine.Donnees.AlerteTypee;
import tn.tukhnanutha.rapports.domaine.Donnees.PredictionInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.AlerteInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Audience;
import tn.tukhnanutha.rapports.domaine.Donnees.CommandeInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Donnees.IncidentInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.InterventionInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Transition;
import tn.tukhnanutha.rapports.domaine.PerimetreRapports;
import tn.tukhnanutha.rapports.domaine.Periode;
import tn.tukhnanutha.rapports.domaine.Section;
import tn.tukhnanutha.rapports.dto.IndicateursDto;
import tn.tukhnanutha.rapports.dto.IndicateursDto.DisponibiliteDto;
import tn.tukhnanutha.rapports.dto.IndicateursDto.Ligne;
import tn.tukhnanutha.rapports.dto.IndicateursDto.LignePorteur;
import tn.tukhnanutha.rapports.stockage.AgregatHoraireRepository;
import tn.tukhnanutha.rapports.stockage.AlerteRapportRepository;
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.IncidentRapport;
import tn.tukhnanutha.rapports.stockage.IncidentRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapport;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.PredictionRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Calcule les indicateurs d'une période, sur les Porteurs filtrés, dans le périmètre de l'utilisateur. */
@Service
public class IndicateursService {
    @org.springframework.beans.factory.annotation.Value("${ia.validite-prediction-secondes:${IA_VALIDITE_PREDICTION_S:60}}")
    private long validitePredictionSecondes;

    /** Demande du tableau de bord : période (dates pour PERSONNALISEE), ville et type facultatifs. */
    public record Requete(Periode periode, LocalDate debut, LocalDate fin, String ville, String type) {
    }

    private final Clock horloge;
    private final RapportsProperties proprietes;
    private final PorteurRapportRepository porteurs;
    private final TransitionParcRepository transitionsParc;
    private final TransitionStatutRepository transitionsStatut;
    private final AgregatHoraireRepository agregats;
    private final AudienceHeureRepository audiences;
    private final AlerteRapportRepository alertes;
    private final CommandeRapportRepository commandes;
    private final InterventionRapportRepository interventions;
    private final PredictionRapportRepository predictions;
    private final IncidentRapportRepository incidents;

    public IndicateursService(Clock horloge, RapportsProperties proprietes, PorteurRapportRepository porteurs,
                              TransitionParcRepository transitionsParc, TransitionStatutRepository transitionsStatut,
                              AgregatHoraireRepository agregats, AudienceHeureRepository audiences,
                              AlerteRapportRepository alertes, CommandeRapportRepository commandes,
                              InterventionRapportRepository interventions, PredictionRapportRepository predictions,
                              IncidentRapportRepository incidents) {
        this.incidents = incidents;
        this.predictions = predictions;
        this.horloge = horloge;
        this.proprietes = proprietes;
        this.porteurs = porteurs;
        this.transitionsParc = transitionsParc;
        this.transitionsStatut = transitionsStatut;
        this.agregats = agregats;
        this.audiences = audiences;
        this.alertes = alertes;
        this.commandes = commandes;
        this.interventions = interventions;
    }

    @Transactional(readOnly = true)
    public IndicateursDto calculer(Requete r, PerimetreRapports perimetre) {
        Instant maintenant = horloge.instant();
        Periode.Calculee p;
        try {
            p = (r.periode() == null ? Periode.SEPT_JOURS : r.periode())
                    .calculer(r.debut(), r.fin(), maintenant, proprietes.fuseau());
        } catch (IllegalArgumentException e) {
            throw new ParametresInvalidesException(e.getMessage());
        }
        List<PorteurRapport> tous = porteurs.findAll();
        List<PorteurRapport> choisis = tous.stream()
                .filter(x -> vide(r.ville()) || r.ville().equalsIgnoreCase(x.getVille()))
                .filter(x -> vide(r.type()) || r.type().equalsIgnoreCase(x.getType()))
                .toList();
        List<String> codes = choisis.stream().map(PorteurRapport::getCode).toList();
        Map<String, String> villes = new HashMap<>();
        choisis.forEach(x -> villes.put(x.getCode(), x.getVille() == null ? "?" : x.getVille()));

        List<Horaire> horaires = codes.isEmpty() ? List.of()
                : agregats.findByPorteurCodeInAndHeureGreaterThanEqualAndHeureLessThan(codes, p.debut(), p.fin())
                .stream().map(a -> new Horaire(a.getPorteurCode(), a.getHeure(), a.getSolaireWh(), a.getEolienWh(),
                        a.getConsommationWh(), a.getSommeUtilisateurs(), a.getNbMesures(), a.getMesuresAvecEcran(),
                        a.getMesuresEcranActif())).toList();

        DisponibiliteDto disponibilite = perimetre.voit(Section.DISPONIBILITE) || perimetre.voit(Section.DISPONIBILITE_RESEAU)
                || perimetre.voit(Section.DISPONIBILITE_ECRANS)
                ? disponibilite(choisis, p, horaires, perimetre) : null;
        CalculEnergie.Resultat energie = perimetre.voit(Section.ENERGIE)
                ? CalculEnergie.calculer(horaires, p.tranches(), villes) : null;
        CalculAlertes.Resultat alertesResultat = perimetre.voit(Section.ALERTES)
                ? CalculAlertes.calculer(alertes(codes, p, perimetre), p.tranches(), perimetre.filiale()) : null;
        CalculCommandes.Resultat commandesResultat = perimetre.voit(Section.COMMANDES)
                ? CalculCommandes.calculer(commandes(codes, p)) : null;
        CalculInterventions.Resultat interventionsResultat = perimetre.voit(Section.INTERVENTIONS)
                ? CalculInterventions.calculer(interventions(codes, p, perimetre)) : null;
        CalculAudience.Resultat audience = perimetre.voit(Section.AUDIENCE)
                ? CalculAudience.calculer(horaires, audiences(codes, p), villes) : null;
        CalculPredictions.Resultat predictionsResultat = perimetre.voit(Section.PREDICTIONS)
                ? predictions(choisis, p, maintenant) : null;
        CalculIncidents.Resultat incidentsResultat = perimetre.voit(Section.INCIDENTS)
                ? CalculIncidents.calculer(incidentsDuPerimetre(codes, p, perimetre), maintenant,
                perimetre.filiale() == null || perimetre.filiale().voitTout()) : null;

        return new IndicateursDto(
                new IndicateursDto.PeriodeDto(p.periode(), p.libelle(), p.debut(), p.fin()),
                vide(r.ville()) ? null : r.ville(), vide(r.type()) ? null : r.type().toUpperCase(),
                tous.stream().map(PorteurRapport::getVille).filter(Objects::nonNull).distinct().sorted().toList(),
                tous.stream().map(PorteurRapport::getType).filter(Objects::nonNull).distinct().sorted().toList(),
                perimetre.filiale() == null ? null : perimetre.filiale().name(),
                perimetre.sections().stream().sorted().toList(), choisis.size(), maintenant,
                disponibilite, energie, alertesResultat, commandesResultat, interventionsResultat, audience,
                predictionsResultat, incidentsResultat);
    }

    /** Incidents créés sur la période pour ces Porteurs ; un responsable ne voit que ceux ayant une alerte de sa filiale. */
    private List<IncidentInfo> incidentsDuPerimetre(Collection<String> codes, Periode.Calculee p, PerimetreRapports perimetre) {
        if (codes.isEmpty()) {
            return List.of();
        }
        List<IncidentInfo> tous = incidentsDe(incidents.findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(
                codes, p.debut(), p.fin()), null);
        return tous.stream().filter(i -> i.metriques().isEmpty() ? perimetre.metriques() == null
                : i.metriques().stream().anyMatch(perimetre::inclutMetrique)).toList();
    }

    /**
     * Incidents du service Incidents tels que gardés ici ; si une filiale est donnée, seulement ceux qui ont au moins
     * une alerte de sa filiale (TPOT les voit tous).
     */
    public static List<IncidentInfo> incidentsDe(List<IncidentRapport> lignes, tn.tukhnanutha.rapports.domaine.Filiale filiale) {
        return lignes.stream().map(i -> new IncidentInfo(i.getId(), i.getNumero(), i.getPorteurCode(), i.getPriorite(),
                        i.getStatut(), i.getCreeLe(), i.getDebutSla(), i.getEcheanceAcquittement(), i.getEcheanceResolution(),
                        i.getAcquitteLe(), i.getResoluLe(), i.isAcquittementManque(), i.isResolutionManquee(),
                        i.getEscaladeMax(), liste(i.getMetriques()), liste(i.getTechniciens())))
                .filter(i -> filiale == null || filiale.voitTout() || i.metriques().stream().anyMatch(filiale::concerne))
                .toList();
    }

    private static java.util.Set<String> liste(String csv) {
        return csv == null || csv.isBlank() ? java.util.Set.of()
                : java.util.Arrays.stream(csv.split(",")).filter(s -> !s.isBlank()).collect(Collectors.toCollection(java.util.TreeSet::new));
    }

    /** Alertes (règles et préventives) depuis 6 h avant la période : une alerte préventive peut précéder la panne. */
    private CalculPredictions.Resultat predictions(List<PorteurRapport> choisis, Periode.Calculee p, Instant maintenant) {
        List<String> codes = choisis.stream().map(PorteurRapport::getCode).toList();
        Map<String, PorteurRapport> parCode = choisis.stream().collect(Collectors.toMap(PorteurRapport::getCode, x -> x));
        List<AlerteTypee> lesAlertes = codes.isEmpty() ? List.of()
                : alertes.findByPorteurCodeInAndOuverteAtGreaterThanEqualAndOuverteAtLessThan(codes,
                        p.debut().minus(java.time.Duration.ofHours(6)), p.fin()).stream()
                .map(a -> new AlerteTypee(a.getId(), a.getPorteurCode(), a.getMetrique(), a.getSeverite(), a.getType(),
                        a.getOuverteAt(), a.getResolueAt())).toList();
        List<PredictionInfo> dernieres = codes.isEmpty() ? List.of() : predictions.findAllById(codes).stream()
                .filter(x -> !"RETIRE".equals(parCode.get(x.getPorteurCode()).getStatutParc())
                        && !"EN_MAINTENANCE".equals(parCode.get(x.getPorteurCode()).getStatutParc()))
                .map(x -> EspacesService.prediction(x, parCode.get(x.getPorteurCode()), validitePredictionSecondes)).toList();
        return CalculPredictions.calculer(lesAlertes, p.debut(), p.fin(), dernieres, maintenant);
    }

    private DisponibiliteDto disponibilite(List<PorteurRapport> choisis, Periode.Calculee p, List<Horaire> horaires,
                                           PerimetreRapports perimetre) {
        List<String> codes = choisis.stream().map(PorteurRapport::getCode).toList();
        Map<String, List<Transition>> statuts = codes.isEmpty() ? Map.of()
                : transitionsStatut.findByPorteurCodeInOrderByHorodatageAsc(codes).stream()
                .collect(Collectors.groupingBy(t -> t.getPorteurCode(), Collectors.mapping(
                        t -> new Transition(t.getPorteurCode(), t.getHorodatage(), t.getAncienStatut(), t.getNouveauStatut()),
                        Collectors.toList())));
        Map<String, List<Transition>> parc = codes.isEmpty() ? Map.of()
                : transitionsParc.findByPorteurCodeInOrderByHorodatageAsc(codes).stream()
                .collect(Collectors.groupingBy(t -> t.getPorteurCode(), Collectors.mapping(
                        t -> new Transition(t.getPorteurCode(), t.getHorodatage(), null, t.getStatutParc()),
                        Collectors.toList())));
        Map<String, Instant> premieres = new HashMap<>();
        if (!codes.isEmpty()) {
            agregats.premieresHeures(codes).forEach(l -> premieres.put((String) l[0], (Instant) l[1]));
        }

        boolean global = perimetre.voit(Section.DISPONIBILITE);
        boolean reseau = perimetre.voit(Section.DISPONIBILITE_RESEAU) || global;
        boolean ecrans = perimetre.voit(Section.DISPONIBILITE_ECRANS) || global;

        Durees total = Durees.AUCUNE;
        Map<String, Durees> parVille = new TreeMap<>();
        List<LignePorteur> parPorteur = new ArrayList<>();
        for (PorteurRapport x : choisis) {
            Durees d = CalculDisponibilite.calculer(statuts.getOrDefault(x.getCode(), List.of()),
                    parc.getOrDefault(x.getCode(), List.of()), premieres.get(x.getCode()), p.debut(), p.fin());
            total = total.plus(d);
            parVille.merge(ville(x), d, Durees::plus);
            List<Horaire> siens = horaires.stream().filter(h -> h.code().equals(x.getCode())).toList();
            if (d.total() > 0 || !siens.isEmpty()) {
                parPorteur.add(new LignePorteur(x.getCode(), ville(x), x.getType(),
                        global ? d.taux() : null, global ? d.tauxDegrade() : null, reseau ? d.tauxReseau() : null,
                        ecrans ? CalculDisponibilite.tauxEcrans(siens) : null));
            }
        }
        parPorteur.sort(Comparator.comparing(LignePorteur::code));

        List<Ligne> villes = parVille.entrySet().stream().map(e -> new Ligne(e.getKey(),
                global ? e.getValue().taux() : null, reseau ? e.getValue().tauxReseau() : null,
                ecrans ? CalculDisponibilite.tauxEcrans(horaires.stream()
                        .filter(h -> e.getKey().equals(villeDe(choisis, h.code()))).toList()) : null)).toList();

        Map<String, List<Transition>> statutsFinal = statuts;
        List<Ligne> evolution = p.tranches().stream().map(t -> {
            Durees d = Durees.AUCUNE;
            for (PorteurRapport x : choisis) {
                d = d.plus(CalculDisponibilite.calculer(statutsFinal.getOrDefault(x.getCode(), List.of()),
                        parc.getOrDefault(x.getCode(), List.of()), premieres.get(x.getCode()), t.debut(), t.fin()));
            }
            List<Horaire> dansTranche = horaires.stream()
                    .filter(h -> !h.heure().isBefore(t.debut()) && h.heure().isBefore(t.fin())).toList();
            return new Ligne(t.libelle(), global ? d.taux() : null, reseau ? d.tauxReseau() : null,
                    ecrans ? CalculDisponibilite.tauxEcrans(dansTranche) : null);
        }).toList();

        return new DisponibiliteDto(global ? total.taux() : null, global ? total.tauxDegrade() : null,
                reseau ? total.tauxReseau() : null, ecrans ? CalculDisponibilite.tauxEcrans(horaires) : null,
                villes, evolution, parPorteur);
    }

    private List<AlerteInfo> alertes(Collection<String> codes, Periode.Calculee p, PerimetreRapports perimetre) {
        return codes.isEmpty() ? List.of()
                : alertes.findByPorteurCodeInAndOuverteAtGreaterThanEqualAndOuverteAtLessThan(codes, p.debut(), p.fin())
                .stream().filter(a -> perimetre.inclutMetrique(a.getMetrique()))
                .map(a -> new AlerteInfo(a.getId(), a.getPorteurCode(), a.getMetrique(), a.getSeverite(),
                        a.getOuverteAt(), a.getAcquitteeAt(), a.getResolueAt())).toList();
    }

    private List<CommandeInfo> commandes(Collection<String> codes, Periode.Calculee p) {
        return codes.isEmpty() ? List.of()
                : commandes.findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(codes, p.debut(), p.fin())
                .stream().map(c -> new CommandeInfo(c.getId(), c.getPorteurCode(), c.getType(), c.getStatut())).toList();
    }

    /**
     * Un responsable ne voit que les interventions liées à une alerte de sa filiale ; une intervention sans alerte
     * (créée depuis la fiche d'un Porteur) ne relève d'aucune filiale.
     */
    private List<InterventionInfo> interventions(Collection<String> codes, Periode.Calculee p,
                                                 PerimetreRapports perimetre) {
        return codes.isEmpty() ? List.of()
                : interventions.findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(codes, p.debut(), p.fin())
                .stream()
                .filter(i -> perimetre.inclutMetrique(i.getAlerteMetrique()))
                .map(i -> new InterventionInfo(i.getId(), i.getPorteurCode(), i.getAlerteMetrique(), i.getTechnicien(),
                        i.getTechnicienNom(), i.getStatut(), i.getCreeLe(), i.getDateFin())).toList();
    }

    private List<Audience> audiences(Collection<String> codes, Periode.Calculee p) {
        if (codes.isEmpty()) {
            return List.of();
        }
        LocalDate debut = p.debut().atZone(proprietes.fuseau()).toLocalDate();
        LocalDate fin = p.fin().atZone(proprietes.fuseau()).toLocalDate();
        return audiences.findByPorteurCodeInAndJourBetween(codes, debut, fin).stream()
                .map(a -> new Audience(a.getPorteurCode(), a.getHeureSimulee(), a.getSommeUtilisateurs(), a.getNbMesures()))
                .toList();
    }

    private static String ville(PorteurRapport x) {
        return x.getVille() == null ? "?" : x.getVille();
    }

    private static String villeDe(List<PorteurRapport> choisis, String code) {
        return choisis.stream().filter(x -> x.getCode().equals(code)).findFirst().map(IndicateursService::ville).orElse("?");
    }

    private static boolean vide(String s) {
        return s == null || s.isBlank();
    }
}
