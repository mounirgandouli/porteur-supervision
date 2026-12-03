package tn.tukhnanutha.rapports.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tn.tukhnanutha.rapports.RapportsProperties;
import tn.tukhnanutha.rapports.kafka.Messages.ChangementStatut;
import tn.tukhnanutha.rapports.kafka.Messages.CommandeRecue;
import tn.tukhnanutha.rapports.kafka.Messages.EvenementAlerte;
import tn.tukhnanutha.rapports.kafka.Messages.EvenementParc;
import tn.tukhnanutha.rapports.kafka.Messages.IncidentRecu;
import tn.tukhnanutha.rapports.kafka.Messages.InterventionRecue;
import tn.tukhnanutha.rapports.kafka.Messages.MesureRecue;
import tn.tukhnanutha.rapports.kafka.Messages.PredictionRecue;
import tn.tukhnanutha.rapports.stockage.AgregatHoraire;
import tn.tukhnanutha.rapports.stockage.AgregatHoraireRepository;
import tn.tukhnanutha.rapports.stockage.AlerteRapport;
import tn.tukhnanutha.rapports.stockage.AlerteRapportRepository;
import tn.tukhnanutha.rapports.stockage.AnomalieRapport;
import tn.tukhnanutha.rapports.stockage.AnomalieRapportRepository;
import tn.tukhnanutha.rapports.stockage.AudienceHeure;
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapport;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.IncidentRapport;
import tn.tukhnanutha.rapports.stockage.IncidentRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapport;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapport;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.PredictionRapport;
import tn.tukhnanutha.rapports.stockage.PredictionRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParc;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatut;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Alimente les tables d'agrégats à partir des messages Kafka (JSON brut). Un message illisible est journalisé et
 * ignoré. Les changements d'état (statuts, parc) et les dernières versions des alertes, commandes et interventions
 * sont idempotents : relire un topic ne fausse rien. Les mesures, elles, s'additionnent : le topic n'est lu qu'une fois
 * (offsets validés après chaque lot).
 */
@Service
public class IngestionService {

    /** Durée représentée par une mesure quand on ne connaît pas la précédente (période d'envoi du simulateur). */
    static final Duration INTERVALLE_PAR_DEFAUT = Duration.ofSeconds(5);
    /** Au-delà, le Porteur s'est tu : on ne compte pas le silence comme production ou consommation. */
    static final Duration INTERVALLE_MAX = Duration.ofSeconds(60);

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final ObjectMapper json;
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
    /** Instant de la dernière mesure de chaque Porteur, pour la durée représentée par la suivante. */
    private final Map<String, Instant> derniereMesure = new ConcurrentHashMap<>();

    public IngestionService(ObjectMapper json, RapportsProperties proprietes, PorteurRapportRepository porteurs,
                            TransitionParcRepository transitionsParc, TransitionStatutRepository transitionsStatut,
                            AgregatHoraireRepository agregats, AudienceHeureRepository audiences,
                            AlerteRapportRepository alertes, CommandeRapportRepository commandes,
                            InterventionRapportRepository interventions, PredictionRapportRepository predictions,
                            AnomalieRapportRepository anomalies, IncidentRapportRepository incidents) {
        this.incidents = incidents;
        this.json = json;
        this.proprietes = proprietes;
        this.porteurs = porteurs;
        this.transitionsParc = transitionsParc;
        this.transitionsStatut = transitionsStatut;
        this.agregats = agregats;
        this.audiences = audiences;
        this.alertes = alertes;
        this.commandes = commandes;
        this.interventions = interventions;
        this.predictions = predictions;
        this.anomalies = anomalies;
    }

    @Transactional
    public void traiterParc(String message) {
        EvenementParc e = lire(message, EvenementParc.class, "parc");
        if (e == null || e.porteur() == null || e.porteurCode() == null) {
            return; // SUPPRESSION, PREMIERE_CONNEXION : l'historique reste
        }
        PorteurRapport p = porteur(e.porteurCode());
        p.renseigner(e.porteur().ville(), e.porteur().type());
        p.placer(e.porteur().latitude(), e.porteur().longitude());
        p.changerStatutParc(e.porteur().statut());
        Instant t = e.horodatage();
        String statut = e.porteur().statut();
        if (t != null && statut != null
                && !transitionsParc.existsByPorteurCodeAndHorodatageAndStatutParc(e.porteurCode(), t, statut)) {
            transitionsParc.save(new TransitionParc(e.porteurCode(), t, statut));
        }
    }

    @Transactional
    public void traiterStatut(String message) {
        ChangementStatut c = lire(message, ChangementStatut.class, "statuts");
        if (c == null || c.porteurCode() == null || c.horodatage() == null || c.nouveauStatut() == null) {
            return;
        }
        if (!transitionsStatut.existsByPorteurCodeAndHorodatageAndNouveauStatut(c.porteurCode(), c.horodatage(),
                c.nouveauStatut())) {
            transitionsStatut.save(new TransitionStatut(c.porteurCode(), c.horodatage(), c.ancienStatut(),
                    c.nouveauStatut()));
            PorteurRapport p = porteur(c.porteurCode());
            if (p.getDerniereMesure() == null || !c.horodatage().isBefore(p.getDerniereMesure())) {
                p.changerStatutTechnique(c.nouveauStatut(), c.horodatage());
            }
        }
    }

    /**
     * Un lot de mesures : additionné en mémoire, puis une seule écriture par agrégat touché. L'instant de la dernière
     * mesure de chaque Porteur n'est retenu qu'après le commit : un lot annulé puis rejoué compte les mêmes durées.
     */
    @Transactional
    public void traiterMesures(List<String> messages) {
        Map<String, Instant> dernieres = new HashMap<>();
        Map<String, AgregatHoraire> parHeure = new HashMap<>();
        Map<String, long[]> parHeureSimulee = new HashMap<>();
        Map<String, MesureRecue> derniereDuLot = new HashMap<>();
        for (String message : messages) {
            MesureRecue m = lire(message, MesureRecue.class, "mesures");
            if (m == null || m.porteurCode() == null || m.horodatage() == null) {
                continue;
            }
            derniereDuLot.merge(m.porteurCode(), m, (a, b) -> b.horodatage().isBefore(a.horodatage()) ? a : b);
            Instant heure = m.horodatage().truncatedTo(ChronoUnit.HOURS);
            parHeure.computeIfAbsent(m.porteurCode() + "|" + heure, k -> new AgregatHoraire(m.porteurCode(), heure))
                    .ajouterMesure(dureeRepresentee(m, dernieres) / 3600.0, new AgregatHoraire.Releve(
                            m.productionSolaireW(), m.productionEolienneW(), m.consommationW(), m.utilisateursWifi(),
                            !"D".equals(m.type()), m.ecranActif(), Boolean.TRUE.equals(m.modeEconomie()), m.debitMbps(),
                            m.batteriePct(), m.batteriePct() < proprietes.seuils().batterieFaiblePct(), m.temperatureC(),
                            m.humiditePct(), m.ventKmh()));
            Integer heureSimulee = heureSimulee(m.heureSimulee());
            if (heureSimulee != null) {
                LocalDate jour = m.horodatage().atZone(proprietes.fuseau()).toLocalDate();
                long[] s = parHeureSimulee.computeIfAbsent(m.porteurCode() + "|" + jour + "|" + heureSimulee,
                        k -> new long[2]);
                s[0] += m.utilisateursWifi();
                s[1]++;
            }
        }
        derniereDuLot.forEach((code, m) -> {
            PorteurRapport p = porteur(code);
            p.renseigner(m.ville(), m.type());
            p.placer(m.latitude(), m.longitude());
            p.appliquerMesure(m.horodatage(), m.batteriePct(), m.debitMbps(), m.utilisateursWifi(), m.ecranActif(),
                    m.modeEconomie(), m.contenuEcran(), m.temperatureC(), m.humiditePct(), m.ventKmh(),
                    m.productionSolaireW() + m.productionEolienneW(), m.consommationW(),
                    proprietes.seuils().batterieFaiblePct());
        });
        parHeure.values().forEach(delta -> agregats.findByPorteurCodeAndHeure(delta.getPorteurCode(), delta.getHeure())
                .orElseGet(() -> agregats.save(new AgregatHoraire(delta.getPorteurCode(), delta.getHeure())))
                .ajouter(delta));
        parHeureSimulee.forEach((cle, s) -> {
            String[] p = cle.split("\\|");
            LocalDate jour = LocalDate.parse(p[1]);
            int heure = Integer.parseInt(p[2]);
            audiences.findByPorteurCodeAndJourAndHeureSimulee(p[0], jour, heure)
                    .orElseGet(() -> audiences.save(new AudienceHeure(p[0], jour, heure)))
                    .ajouter(s[0], s[1]);
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    derniereMesure.putAll(dernieres);
                }
            });
        } else {
            derniereMesure.putAll(dernieres);
        }
    }

    /**
     * Deux formats coexistent dans l'historique du topic : {"type": …, "alerte": {…}} aujourd'hui, et l'alerte seule
     * (premières versions du service Alertes). Les deux sont pris en compte.
     */
    @Transactional
    public void traiterAlerte(String message) {
        EvenementAlerte.Alerte a;
        try {
            JsonNode racine = json.readTree(message);
            a = json.treeToValue(racine.has("alerte") ? racine.get("alerte") : racine, EvenementAlerte.Alerte.class);
        } catch (Exception e) {
            log.warn("Message du topic alertes ignoré : {}", e.getMessage());
            return;
        }
        if (a == null || a.id() == null || a.porteurCode() == null) {
            return;
        }
        alertes.findById(a.id()).orElseGet(() -> alertes.save(new AlerteRapport(a.id(), a.porteurCode())))
                .appliquer(a.metrique(), a.severite(), a.statut(), a.ouverteAt(), a.acquitteeAt(), a.resolueAt(),
                        a.type());
    }

    /**
     * Prédictions de l'IA (BF8) : la dernière de chaque Porteur est gardée ; une anomalie commence quand une prédiction
     * anormale suit une prédiction normale (ou change de métrique) et se prolonge tant que la métrique reste la même.
     */
    @Transactional
    public void traiterPredictions(List<String> messages) {
        Map<String, PredictionRapport> lues = new HashMap<>();
        for (String message : messages) {
            PredictionRecue p = lire(message, PredictionRecue.class, "predictions");
            if (p == null || p.porteurCode() == null || p.horodatage() == null) {
                continue;
            }
            PredictionRapport derniere = lues.computeIfAbsent(p.porteurCode(), code -> predictions.findById(code)
                    .orElseGet(() -> predictions.save(new PredictionRapport(code))));
            boolean anomaliePrecedente = derniere.isAnomalie();
            String metriquePrecedente = derniere.getMetriqueEnCause();
            boolean anomalie = Boolean.TRUE.equals(p.anomalie());
            double score = p.scoreAnomalie() == null ? 0 : p.scoreAnomalie();
            if (!derniere.appliquer(p.mesureLe() != null ? p.mesureLe() : p.horodatage(), p.batteriePct(), p.autonomieH(), p.risque() == null ? 0 : p.risque(),
                    anomalie, score, p.metriqueEnCause(), p.metriqueAlerte(), p.explication(), p.anomalieExplication())) {
                continue; // plus ancienne que la dernière connue
            }
            derniere.dater(p.calculeeLe(), p.expireLe());
            if (!anomalie) {
                continue;
            }
            AnomalieRapport enCours = anomaliePrecedente && p.metriqueEnCause() != null
                    && p.metriqueEnCause().equals(metriquePrecedente)
                    ? anomalies.findFirstByPorteurCodeOrderByDebutDesc(p.porteurCode()).orElse(null) : null;
            if (enCours != null) {
                enCours.prolonger(p.horodatage(), p.anomalieExplication(), score);
            } else {
                anomalies.save(new AnomalieRapport(p.porteurCode(), p.horodatage(), p.metriqueEnCause(),
                        p.metriqueAlerte(), p.anomalieExplication(), score));
            }
        }
    }

    /** Incident (BF11) : le dernier instantané reçu est gardé, un instantané plus ancien est ignoré. */
    @Transactional
    public void traiterIncident(String message) {
        IncidentRecu i = lire(message, IncidentRecu.class, "incidents");
        if (i == null || i.id() == null || i.porteurCode() == null) {
            return;
        }
        incidents.findById(i.id()).orElseGet(() -> incidents.save(new IncidentRapport(i.id(), i.porteurCode())))
                .appliquer(i.numero(), i.statut(), i.priorite(), i.creeLe(), i.debutSla(), i.echeanceAcquittement(),
                        i.echeanceResolution(), i.acquitteLe(), i.resoluLe(), i.clotureLe(),
                        i.reouvertures() == null ? 0 : i.reouvertures(), Boolean.TRUE.equals(i.acquittementManque()),
                        Boolean.TRUE.equals(i.resolutionManquee()), i.escaladeMax(), joindre(i.metriques()),
                        joindre(i.techniciens()), i.heureServeur());
    }

    private static String joindre(java.util.Set<String> valeurs) {
        return valeurs == null ? "" : String.join(",", new java.util.TreeSet<>(valeurs));
    }

    @Transactional
    public void traiterCommande(String message) {
        CommandeRecue c = lire(message, CommandeRecue.class, "commandes");
        if (c == null || c.id() == null) {
            return;
        }
        commandes.findById(c.id()).orElseGet(() -> commandes.save(new CommandeRapport(c.id(), c.porteurCode())))
                .appliquer(c.type(), c.statut(), c.creeLe(), c.dateFin());
    }

    @Transactional
    public void traiterIntervention(String message) {
        InterventionRecue i = lire(message, InterventionRecue.class, "interventions");
        if (i == null || i.id() == null) {
            return;
        }
        interventions.findById(i.id())
                .orElseGet(() -> interventions.save(new InterventionRapport(i.id(), i.porteurCode())))
                .appliquer(i.alerteMetrique(), i.technicien(), i.technicienNom(), i.statut(), i.creeLe(), i.dateFin());
    }

    /**
     * Durée (s) depuis la mesure précédente du même Porteur (dans l'ordre de réception), bornée à 60 s ;
     * 5 s si on ne la connaît pas ou si l'horodatage recule.
     */
    private double dureeRepresentee(MesureRecue m, Map<String, Instant> dernieresDuLot) {
        Instant precedente = dernieresDuLot.containsKey(m.porteurCode())
                ? dernieresDuLot.get(m.porteurCode()) : derniereMesure.get(m.porteurCode());
        dernieresDuLot.put(m.porteurCode(), m.horodatage());
        Duration d = precedente == null ? INTERVALLE_PAR_DEFAUT : Duration.between(precedente, m.horodatage());
        if (d.isNegative() || d.isZero()) {
            d = INTERVALLE_PAR_DEFAUT;
        }
        return (d.compareTo(INTERVALLE_MAX) > 0 ? INTERVALLE_MAX : d).toMillis() / 1000.0;
    }

    private PorteurRapport porteur(String code) {
        return porteurs.findById(code).orElseGet(() -> porteurs.save(new PorteurRapport(code)));
    }

    private static Integer heureSimulee(String hhmm) {
        if (hhmm == null || hhmm.length() < 2) {
            return null;
        }
        try {
            int h = Integer.parseInt(hhmm.substring(0, 2));
            return h >= 0 && h < 24 ? h : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private <T> T lire(String message, Class<T> type, String topic) {
        try {
            return json.readValue(message, type);
        } catch (Exception e) {
            log.warn("Message du topic {} ignoré : {}", topic, e.getMessage());
            return null;
        }
    }
}
