package tn.tukhnanutha.incidents.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tn.tukhnanutha.incidents.IncidentsProperties;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.depot.NotificationCourrielRepository;
import tn.tukhnanutha.incidents.domaine.AlerteIncident;
import tn.tukhnanutha.incidents.domaine.Incident;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.domaine.NotificationCourriel;
import tn.tukhnanutha.incidents.domaine.PolitiqueEscalade;
import tn.tukhnanutha.incidents.domaine.Priorite;
import tn.tukhnanutha.incidents.domaine.Regroupement;
import tn.tukhnanutha.incidents.domaine.StatutIncident;
import tn.tukhnanutha.incidents.domaine.TypeEvenement;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.kafka.AlerteRecue;
import tn.tukhnanutha.incidents.kafka.CampagneRecue;
import tn.tukhnanutha.incidents.kafka.InterventionRecue;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import tn.tukhnanutha.incidents.domaine.OperationRefuseeException;
import java.util.EnumSet;

/**
 * Applique les alertes et les interventions reçues aux incidents. Toutes les modifications passent par une seule
 * section critique et une transaction (un seul serveur : les écouteurs Kafka, les actions des opérateurs et les
 * tâches planifiées ne se chevauchent pas). L'événement {@link RelaisIncidents.IncidentModifie} est levé dans la
 * transaction et ne part sur Kafka qu'après le commit.
 */
@Service
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);

    private final IncidentRepository incidents;
    private final ServiceSla sla;
    private final Clock horloge;
    private final ApplicationEventPublisher evenements;
    private final TransactionTemplate transaction;
    private final IncidentsProperties proprietes;
    private final NotificationCourrielRepository notifications;
    private final Object verrou = new Object();

    public IncidentService(IncidentRepository incidents, ServiceSla sla, Clock horloge,
                           ApplicationEventPublisher evenements, TransactionTemplate transaction,
                           IncidentsProperties proprietes, NotificationCourrielRepository notifications) {
        this.incidents = incidents;
        this.sla = sla;
        this.horloge = horloge;
        this.evenements = evenements;
        this.transaction = transaction;
        this.proprietes = proprietes;
        this.notifications = notifications;
    }

    // ------------------------------------------------------------------ alertes

    public void traiterAlerte(AlerteRecue recue) {
        AlerteIncident alerte = recue == null ? null : recue.versAlerteIncident();
        if (alerte == null) {
            log.warn("Alerte inexploitable ignorée : {}", recue);
            return;
        }
        synchronized (verrou) {
            transaction.executeWithoutResult(s -> appliquerAlerte(recue.porteurCode(), alerte));
        }
    }

    private void appliquerAlerte(String porteurCode, AlerteIncident alerte) {
        Instant maintenant = horloge.instant();
        var configuration = sla.courante();
        // une alerte appartient à un seul incident, même ancien : on met seulement son état à jour
        var proprietaire = incidents.trouverParAlerte(alerte.getAlerteId());
        if (proprietaire.isPresent()) {
            Incident i = proprietaire.get();
            if (i.getStatut() != StatutIncident.CLOTURE) {
                modifier(i, () -> i.accueillir(alerte, maintenant, configuration), maintenant);
            }
            return;
        }
        Incident dernier = incidents.findFirstByPorteurCodeOrderByIdDesc(porteurCode).orElse(null);
        switch (Regroupement.decider(dernier, alerte)) {
            case IGNORER -> log.debug("Alerte {} déjà terminée, sans incident : ignorée", alerte.getAlerteId());
            case CREER -> {
                Incident i = incidents.saveAndFlush(Incident.ouvrir(porteurCode, alerte, maintenant, configuration));
                log.info("Incident {} ouvert sur {} ({})", i.getNumero(), porteurCode, i.getPriorite());
                publier(i, maintenant);
            }
            case RATTACHER, ROUVRIR -> modifier(dernier, () -> dernier.accueillir(alerte, maintenant, configuration), maintenant);
        }
    }

    // ------------------------------------------------------------------ campagnes d'affichage (BF12)

    /**
     * Extinction d'écran pendant une campagne en cours : elle est traitée comme une alerte d'écran MAJEURE (identifiant
     * négatif = -interruption), ce qui relève l'incident du Porteur à Haute au moins avec la mention de la campagne,
     * ou en ouvre un s'il n'y en a pas. La fin de l'interruption résout cette alerte.
     */
    public void traiterCampagne(CampagneRecue recue) {
        AlerteRecue alerte = recue == null ? null : recue.versAlerteRecue();
        if (alerte == null) {
            return; // type d'événement ou cause qui ne concerne pas les incidents
        }
        traiterAlerte(alerte);
    }

    // ------------------------------------------------------------------ interventions

    public void traiterIntervention(InterventionRecue recue) {
        if (recue == null || recue.incidentId() == null || recue.id() == null || recue.statut() == null) {
            return; // intervention qui ne vient pas d'un incident
        }
        synchronized (verrou) {
            transaction.executeWithoutResult(s -> {
                Instant maintenant = horloge.instant();
                var incident = incidents.findById(recue.incidentId());
                if (incident.isEmpty()) {
                    log.warn("Intervention {} liée à l'incident {} inconnu : ignorée", recue.id(), recue.incidentId());
                    return;
                }
                Incident i = incident.get();
                String auteur = recue.createur() == null ? Incident.SYSTEME : recue.createur();
                modifier(i, () -> i.suivreIntervention(recue.id(), recue.technicien(), recue.statut(), auteur, maintenant),
                        maintenant);
            });
        }
    }

    // ------------------------------------------------------------------ actions des opérateurs

    public IncidentDto acquitter(Long id, String auteur) {
        return agir(id, (i, maintenant) -> i.acquitter(auteur, maintenant));
    }

    public IncidentDto resoudre(Long id, String auteur, String commentaire) {
        return agir(id, (i, maintenant) -> i.resoudre(auteur, commentaire, maintenant));
    }

    /**
     * Réévalue la proposition de résolution de tous les incidents actifs (idempotent) : la proposition n'est recalculée
     * qu'à chaque événement d'alerte ou d'intervention, donc un incident dont les alertes se sont résolues avant la
     * mise à jour de la règle (ou pendant un arrêt du service) attendrait le prochain événement.
     *
     * @return le nombre d'incidents dont la proposition a changé
     */
    public int reevaluerPropositions() {
        synchronized (verrou) {
            return transaction.execute(s -> {
                Instant maintenant = horloge.instant();
                int n = 0;
                for (Incident i : incidents.findByStatutIn(EnumSet.of(StatutIncident.OUVERT, StatutIncident.ACQUITTE,
                        StatutIncident.EN_INTERVENTION))) {
                    boolean avant = i.isResolutionProposee();
                    modifier(i, () -> i.actualiserProposition(maintenant), maintenant);
                    if (avant != i.isResolutionProposee()) {
                        n++;
                    }
                }
                return n;
            });
        }
    }

    /** Identifiants des incidents actifs dont la résolution est proposée (alertes résolues, aucune intervention en cours). */
    public List<Long> resolvables() {
        synchronized (verrou) {
            return transaction.execute(s -> incidents.findByStatutIn(EnumSet.of(StatutIncident.OUVERT,
                            StatutIncident.ACQUITTE, StatutIncident.EN_INTERVENTION)).stream()
                    .filter(Incident::isResolutionProposee).map(Incident::getId).toList());
        }
    }

    /**
     * Résout d'un coup tous les incidents actuellement proposés à la résolution, avec le même commentaire. Chacun est
     * résolu dans sa propre transaction ; un incident qui ne l'est plus (alerte revenue entre-temps) est ignoré.
     *
     * @return le nombre d'incidents résolus
     */
    public int resoudreResolvables(String auteur, String commentaire) {
        int n = 0;
        for (Long id : resolvables()) {
            try {
                resoudre(id, auteur, commentaire);
                n++;
            } catch (OperationRefuseeException e) {
                log.info("Incident {} non résolu dans l'action groupée : {}", id, e.getMessage());
            }
        }
        log.info("Résolution groupée par {} : {} incident(s) résolu(s)", auteur, n);
        return n;
    }

    public IncidentDto commenter(Long id, String auteur, String texte) {
        return agir(id, (i, maintenant) -> i.noter(TypeEvenement.COMMENTAIRE, auteur, texte.trim(), maintenant));
    }

    private IncidentDto agir(Long id, java.util.function.BiConsumer<Incident, Instant> action) {
        synchronized (verrou) {
            return transaction.execute(s -> {
                Instant maintenant = horloge.instant();
                Incident i = incidents.findById(id).orElseThrow(() -> new IncidentIntrouvableException(id));
                modifier(i, () -> action.accept(i, maintenant), maintenant);
                return IncidentDto.depuis(i, maintenant);
            });
        }
    }

    // ------------------------------------------------------------------ escalade

    /**
     * Déclenche les paliers d'escalade échus (rappel, niveau 1, niveau 2) : chaque palier est enregistré dans
     * l'incident (une fois par cycle d'ouverture) avec une ligne d'e-mails à envoyer, puis l'incident est publié.
     * L'envoi des notifications se fait ensuite, hors transaction.
     */
    public List<Declenchement> declencherEscalades() {
        synchronized (verrou) {
            List<Declenchement> resultat = transaction.execute(s -> {
                Instant maintenant = horloge.instant();
                List<Declenchement> declenches = new java.util.ArrayList<>();
                for (Incident i : incidents.findByStatutIn(java.util.EnumSet.of(StatutIncident.OUVERT,
                        StatutIncident.ACQUITTE, StatutIncident.EN_INTERVENTION))) {
                    List<NiveauEscalade> paliers = PolitiqueEscalade.aEmettre(i, maintenant);
                    if (paliers.isEmpty()) {
                        continue;
                    }
                    for (NiveauEscalade palier : paliers) {
                        i.enregistrerEscalade(palier, maintenant);
                        notifications.save(new NotificationCourriel(i.getId(), i.getReouvertures(), palier, maintenant));
                        log.info("Incident {} : {}", i.getNumero(), palier);
                    }
                    incidents.save(i);
                    publier(i, maintenant);
                    IncidentDto dto = IncidentDto.depuis(i, maintenant);
                    paliers.forEach(p -> declenches.add(new Declenchement(dto, p)));
                }
                return declenches;
            });
            return resultat == null ? List.of() : resultat;
        }
    }

    // ------------------------------------------------------------------ clôture automatique

    /** Clôture les incidents résolus depuis plus que le délai configuré. Renvoie leur nombre. */
    public int cloturerEchus() {
        synchronized (verrou) {
            Integer n = transaction.execute(s -> {
                Instant maintenant = horloge.instant();
                int compte = 0;
                for (Incident i : incidents.findByStatut(StatutIncident.RESOLU)) {
                    if (i.cloturer(proprietes.delaiCloture(), maintenant)) {
                        publier(i, maintenant);
                        compte++;
                    }
                }
                return compte;
            });
            return n == null ? 0 : n;
        }
    }

    // ------------------------------------------------------------------ utilitaires

    /**
     * Exécute un changement sur l'incident et le publie seulement s'il a eu un effet visible (statut, priorité,
     * proposition de résolution ou nouvelle ligne de chronologie).
     */
    void modifier(Incident i, Runnable changement, Instant maintenant) {
        Empreinte avant = Empreinte.de(i);
        changement.run();
        if (!avant.equals(Empreinte.de(i))) {
            incidents.save(i);
            publier(i, maintenant);
        }
    }

    void publier(Incident i, Instant maintenant) {
        evenements.publishEvent(new RelaisIncidents.IncidentModifie(IncidentDto.depuis(i, maintenant)));
    }

    private record Empreinte(StatutIncident statut, Priorite priorite, boolean proposition, int lignes, int alertes) {
        static Empreinte de(Incident i) {
            return new Empreinte(i.getStatut(), i.getPriorite(), i.isResolutionProposee(), i.getEvenements().size(),
                    i.getAlertes().size());
        }
    }

    public List<Incident> incidentsRecents() {
        return incidents.findTop500ByOrderByIdDesc();
    }
}
