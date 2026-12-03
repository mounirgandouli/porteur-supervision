package tn.tukhnanutha.rapports.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.rapports.service.IngestionService;

import java.util.List;

/**
 * Abonnements Kafka du service Rapports, un groupe par topic (l'id de l'écouteur : « rapports-mesures »…), offsets
 * validés : au premier démarrage tout
 * l'historique gardé par Kafka est relu (auto-offset-reset: earliest), ensuite chaque message est traité une fois.
 * Les mesures arrivent par lots (une écriture par agrégat et par lot). Aucune exception ne remonte au conteneur.
 */
@Component
@ConditionalOnProperty(prefix = "rapports.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonnesRapports {

    private static final Logger log = LoggerFactory.getLogger(AbonnesRapports.class);

    private final IngestionService ingestion;

    public AbonnesRapports(IngestionService ingestion) {
        this.ingestion = ingestion;
    }

    @KafkaListener(topics = "parc", id = "rapports-parc")
    public void parc(String message) {
        proteger("parc", () -> ingestion.traiterParc(message));
    }

    @KafkaListener(topics = "statuts", id = "rapports-statuts")
    public void statuts(String message) {
        proteger("statuts", () -> ingestion.traiterStatut(message));
    }

    @KafkaListener(topics = "mesures", id = "rapports-mesures", batch = "true")
    public void mesures(List<String> messages) {
        proteger("mesures", () -> ingestion.traiterMesures(messages));
    }

    @KafkaListener(topics = "alertes", id = "rapports-alertes")
    public void alertes(String message) {
        proteger("alertes", () -> ingestion.traiterAlerte(message));
    }

    @KafkaListener(topics = "commandes", id = "rapports-commandes")
    public void commandes(String message) {
        proteger("commandes", () -> ingestion.traiterCommande(message));
    }

    @KafkaListener(topics = "interventions", id = "rapports-interventions")
    public void interventions(String message) {
        proteger("interventions", () -> ingestion.traiterIntervention(message));
    }

    /** Incidents et SLA (BF11) : dernier état de chaque incident. */
    @KafkaListener(topics = "incidents", id = "rapports-incidents")
    public void incidents(String message) {
        proteger("incidents", () -> ingestion.traiterIncident(message));
    }

    /** Prédictions de l'IA (BF8), par lots : dernière prédiction par Porteur et anomalies. */
    @KafkaListener(topics = "predictions", id = "rapports-predictions", batch = "true")
    public void predictions(List<String> messages) {
        proteger("predictions", () -> ingestion.traiterPredictions(messages));
    }

    /** Tentatives quand deux topics créent le même Porteur en même temps (conflit de clé, transaction annulée). */
    static final int ESSAIS = 3;

    /**
     * Les écouteurs tournent en parallèle : « parc » et « mesures » peuvent créer la même ligne porteur_rapport au même
     * instant. La transaction perdante est annulée en entier, on la rejoue donc sans risque de double comptage ;
     * au nouvel essai, la ligne existe.
     */
    static void proteger(String topic, Runnable traitement) {
        for (int essai = 1; ; essai++) {
            try {
                traitement.run();
                return;
            } catch (DataIntegrityViolationException e) {
                if (essai >= ESSAIS) {
                    log.error("Message du topic {} non pris en compte après {} essais : {}", topic, essai, e.getMessage());
                    return;
                }
                log.debug("Conflit d'écriture sur le topic {}, nouvel essai", topic);
            } catch (RuntimeException e) {
                log.error("Message du topic {} non pris en compte : {}", topic, e.getMessage());
                return;
            }
        }
    }
}
