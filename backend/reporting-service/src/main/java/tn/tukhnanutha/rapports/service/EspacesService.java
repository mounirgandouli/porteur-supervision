package tn.tukhnanutha.rapports.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.rapports.RapportsProperties;
import tn.tukhnanutha.rapports.domaine.CalculPredictions;
import tn.tukhnanutha.rapports.domaine.Donnees.AlerteTypee;
import tn.tukhnanutha.rapports.domaine.Donnees.AnomalieInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Audience;
import tn.tukhnanutha.rapports.domaine.Donnees.PredictionInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.CommandeInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Donnees.InterventionInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Transition;
import tn.tukhnanutha.rapports.domaine.Filiale;
import tn.tukhnanutha.rapports.domaine.Periode;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.AlerteEspace;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.EtatPorteur;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.Releve;
import tn.tukhnanutha.rapports.domaine.espaces.EspaceIncidents;
import tn.tukhnanutha.rapports.domaine.espaces.EspacePredictions;
import tn.tukhnanutha.rapports.domaine.espaces.Espaces;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.stockage.AgregatHoraire;
import tn.tukhnanutha.rapports.stockage.AgregatHoraireRepository;
import tn.tukhnanutha.rapports.stockage.AlerteRapport;
import tn.tukhnanutha.rapports.stockage.AlerteRapportRepository;
import tn.tukhnanutha.rapports.stockage.AnomalieRapportRepository;
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapport;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapport;
import tn.tukhnanutha.rapports.stockage.IncidentRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapport;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.PredictionRapport;
import tn.tukhnanutha.rapports.stockage.PredictionRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Lit en base ce qu'utilise l'espace d'une filiale, puis le construit (domaine/espaces, sans Spring). */
@Service
public class EspacesService {

    private static final List<String> ALERTES_ACTIVES = List.of("OUVERTE", "ACQUITTEE");
    private static final List<String> INTERVENTIONS_OUVERTES = List.of("PLANIFIEE", "EN_COURS");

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
    private final AnomalieRapportRepository anomalies;
    private final IncidentRapportRepository incidents;

    public EspacesService(Clock horloge, RapportsProperties proprietes, PorteurRapportRepository porteurs,
                          TransitionParcRepository transitionsParc, TransitionStatutRepository transitionsStatut,
                          AgregatHoraireRepository agregats, AudienceHeureRepository audiences,
                          AlerteRapportRepository alertes, CommandeRapportRepository commandes,
                          InterventionRapportRepository interventions, PredictionRapportRepository predictions,
                          AnomalieRapportRepository anomalies, IncidentRapportRepository incidents) {
        this.incidents = incidents;
        this.predictions = predictions;
        this.anomalies = anomalies;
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

    /** Espace de la filiale sur une période (dates seulement pour PERSONNALISEE). */
    @Transactional(readOnly = true)
    public EspaceDto construire(Filiale filiale, Periode periode, LocalDate debut, LocalDate fin) {
        Instant maintenant = horloge.instant();
        Periode.Calculee p;
        try {
            p = (periode == null ? Periode.SEPT_JOURS : periode).calculer(debut, fin, maintenant, proprietes.fuseau());
        } catch (IllegalArgumentException e) {
            throw new ParametresInvalidesException(e.getMessage());
        }
        Contexte c = contexte(filiale, p, maintenant);
        EspaceDto espace = EspacePredictions.completer(Espaces.construire(c), c, predictions(c, p, maintenant));
        // la filiale Données n'a aucune alerte, donc aucun incident
        if (!filiale.voitTout() && filiale.metriques().isEmpty()) {
            return espace;
        }
        return EspaceIncidents.completer(espace, c, IndicateursService.incidentsDe(
                incidents.findAll().stream().filter(i -> i.getCreeLe() != null && !i.getCreeLe().isBefore(p.debut())
                        && i.getCreeLe().isBefore(p.fin())).toList(), filiale));
    }

    /** Prédictions de l'IA (BF8) : dernière par Porteur, anomalies de la période, pannes anticipées. */
    EspacePredictions.ContextePredictions predictions(Contexte c, Periode.Calculee p, Instant maintenant) {
        Map<String, PorteurRapport> parCode = porteurs.findAll().stream()
                .collect(Collectors.toMap(PorteurRapport::getCode, x -> x));
        List<String> suivis = c.suivis().stream().map(EtatPorteur::code).toList();
        List<PredictionInfo> dernieres = suivis.isEmpty() ? List.of() : predictions.findAllById(suivis).stream()
                .map(x -> prediction(x, parCode.get(x.getPorteurCode()), validitePredictionSecondes)).toList();
        List<AnomalieInfo> periode = anomalies.findByDebutLessThanAndFinGreaterThanEqual(p.fin(), p.debut()).stream()
                .map(a -> new AnomalieInfo(a.getPorteurCode(), a.getDebut(), a.getFin(), a.getMetrique(),
                        a.getMetriqueAlerte(), a.getExplication(), a.getScore())).toList();
        List<AlerteTypee> lesAlertes = suivis.isEmpty() ? List.of()
                : alertes.findByPorteurCodeInAndOuverteAtGreaterThanEqualAndOuverteAtLessThan(suivis,
                        p.debut().minus(Duration.ofHours(6)), p.fin()).stream()
                .map(a -> new AlerteTypee(a.getId(), a.getPorteurCode(), a.getMetrique(), a.getSeverite(), a.getType(),
                        a.getOuverteAt(), a.getResolueAt())).toList();
        return new EspacePredictions.ContextePredictions(dernieres, periode,
                CalculPredictions.calculer(lesAlertes, p.debut(), p.fin(), dernieres, maintenant));
    }

    @org.springframework.beans.factory.annotation.Value("${ia.validite-prediction-secondes:${IA_VALIDITE_PREDICTION_S:60}}")
    private long validitePredictionSecondes;

    static PredictionInfo prediction(PredictionRapport x, PorteurRapport porteur) {
        return prediction(x, porteur, 60);
    }

    static PredictionInfo prediction(PredictionRapport x, PorteurRapport porteur, long validite) {
        Instant limite = x.getHorodatage() == null ? null : x.getHorodatage().plusSeconds(validite);
        if (x.getExpireLe() != null && limite != null && x.getExpireLe().isBefore(limite)) limite = x.getExpireLe();
        return new PredictionInfo(x.getPorteurCode(), porteur == null ? null : porteur.getVille(),
                porteur == null ? null : porteur.getType(), x.getHorodatage(), x.getBatteriePct(), x.getAutonomieH(),
                x.getRisque(), x.isAnomalie(), x.getMetriqueEnCause(), x.getMetriqueAlerte(), x.getExplication(),
                x.getAnomalieExplication(), x.getCalculeeLe(), limite);
    }

    Contexte contexte(Filiale f, Periode.Calculee p, Instant maintenant) {
        Instant debutPrecedent = p.debut().minus(Duration.between(p.debut(), p.fin()));
        List<PorteurRapport> tous = porteurs.findAll();
        List<String> codes = tous.stream().map(PorteurRapport::getCode).toList();

        List<AgregatHoraire> lus = codes.isEmpty() ? List.of()
                : agregats.findByPorteurCodeInAndHeureGreaterThanEqualAndHeureLessThan(codes, debutPrecedent, p.fin());
        List<AgregatHoraire> courants = lus.stream().filter(a -> !a.getHeure().isBefore(p.debut())).toList();
        List<AgregatHoraire> precedents = lus.stream().filter(a -> a.getHeure().isBefore(p.debut())).toList();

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

        List<AlerteEspace> periodeAlertes = alertes(codes, debutPrecedent, p.fin(), f);
        List<CommandeRapport> lesCommandes = codes.isEmpty() ? List.of()
                : commandes.findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(codes, debutPrecedent, p.fin());

        return new Contexte(f, maintenant, proprietes.fuseau(), p, debutPrecedent,
                tous.stream().map(EspacesService::etat).toList(),
                courants.stream().map(EspacesService::horaire).toList(),
                precedents.stream().map(EspacesService::horaire).toList(),
                courants.stream().map(EspacesService::releve).toList(),
                precedents.stream().map(EspacesService::releve).toList(),
                audiences(codes, p),
                statuts, parc, premieres,
                periodeAlertes.stream().filter(a -> !a.ouverteAt().isBefore(p.debut())).toList(),
                periodeAlertes.stream().filter(a -> a.ouverteAt().isBefore(p.debut())).toList(),
                alertes.findByStatutIn(ALERTES_ACTIVES).stream().filter(a -> f.concerne(a.getMetrique()))
                        .map(EspacesService::alerte).toList(),
                lesCommandes.stream().filter(c -> !c.getCreeLe().isBefore(p.debut())).map(EspacesService::commande).toList(),
                lesCommandes.stream().filter(c -> c.getCreeLe().isBefore(p.debut())).map(EspacesService::commande).toList(),
                codes.isEmpty() ? List.of()
                        : interventions.findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(codes, p.debut(), p.fin())
                        .stream().filter(i -> visible(f, i)).map(EspacesService::intervention).toList(),
                // toutes les interventions ouvertes : les phrases disent seulement si un Porteur en a une
                interventions.findByStatutIn(INTERVENTIONS_OUVERTES).stream().map(EspacesService::intervention).toList(),
                reglages());
    }

    /** TPOT voit toutes les interventions ; une autre filiale, celles liées à une de ses alertes. */
    private static boolean visible(Filiale f, InterventionRapport i) {
        return f.voitTout() || f.concerne(i.getAlerteMetrique());
    }

    private List<AlerteEspace> alertes(List<String> codes, Instant debut, Instant fin, Filiale f) {
        return codes.isEmpty() ? List.of()
                : alertes.findByPorteurCodeInAndOuverteAtGreaterThanEqualAndOuverteAtLessThan(codes, debut, fin).stream()
                .filter(a -> f.concerne(a.getMetrique())).map(EspacesService::alerte).toList();
    }

    private List<Audience> audiences(List<String> codes, Periode.Calculee p) {
        if (codes.isEmpty()) {
            return List.of();
        }
        LocalDate debut = p.debut().atZone(proprietes.fuseau()).toLocalDate();
        LocalDate fin = p.fin().atZone(proprietes.fuseau()).toLocalDate();
        return audiences.findByPorteurCodeInAndJourBetween(codes, debut, fin).stream()
                .map(a -> new Audience(a.getPorteurCode(), a.getHeureSimulee(), a.getSommeUtilisateurs(), a.getNbMesures()))
                .toList();
    }

    private Contexte.Reglages reglages() {
        var o = proprietes.objectifs();
        return new Contexte.Reglages(proprietes.seuils().batterieFaiblePct(), proprietes.seuils().debitFaibleMbps(),
                proprietes.intervalleAttendu(), proprietes.capacitesBatterieWh(), o.disponibiliteEcransPct(),
                o.porteursConnectesPct(), o.debitMoyenMbps(), o.batterieMoyennePct(), o.bilanKwh(), o.capteursActifsPct(),
                o.donneesRecuesPct(), o.acquittementMin(), o.reussiteCommandesPct());
    }

    private static EtatPorteur etat(PorteurRapport p) {
        return new EtatPorteur(p.getCode(), p.getVille(), p.getType(), p.getLatitude(), p.getLongitude(), p.getStatutParc(),
                p.getStatutTechnique(), p.getDerniereMesure(), p.getBatteriePct(), p.getDebitMbps(), p.getUtilisateurs(),
                p.getEcranActif(), p.getModeEconomie(), p.getContenuEcran(), p.getTemperatureC(), p.getHumiditePct(),
                p.getVentKmh(), p.getProductionW(), p.getConsommationW(), p.getEcranEteintDepuis(), p.getHorsLigneDepuis(),
                p.getBatterieFaibleDepuis());
    }

    private static Horaire horaire(AgregatHoraire a) {
        return new Horaire(a.getPorteurCode(), a.getHeure(), a.getSolaireWh(), a.getEolienWh(), a.getConsommationWh(),
                a.getSommeUtilisateurs(), a.getNbMesures(), a.getMesuresAvecEcran(), a.getMesuresEcranActif());
    }

    private static Releve releve(AgregatHoraire a) {
        return new Releve(a.getPorteurCode(), a.getHeure(), a.getNbMesures(), a.getSommeDebit(), a.getSommeBatterie(),
                a.getMesuresBatterieFaible(), a.getSommeTemperature(), a.getMinTemperature(), a.getMaxTemperature(),
                a.getSommeHumidite(), a.getSommeVent(), a.getMaxVent(), a.getMaxUtilisateurs(), a.getEcranEteintSecondes(),
                a.getMesuresModeEconomie());
    }

    private static AlerteEspace alerte(AlerteRapport a) {
        return new AlerteEspace(a.getId(), a.getPorteurCode(), a.getMetrique(), a.getSeverite(), a.getStatut(),
                a.getOuverteAt(), a.getAcquitteeAt(), a.getResolueAt());
    }

    private static CommandeInfo commande(CommandeRapport c) {
        return new CommandeInfo(c.getId(), c.getPorteurCode(), c.getType(), c.getStatut());
    }

    private static InterventionInfo intervention(InterventionRapport i) {
        return new InterventionInfo(i.getId(), i.getPorteurCode(), i.getAlerteMetrique(), i.getTechnicien(),
                i.getTechnicienNom(), i.getStatut(), i.getCreeLe(), i.getDateFin());
    }
}
