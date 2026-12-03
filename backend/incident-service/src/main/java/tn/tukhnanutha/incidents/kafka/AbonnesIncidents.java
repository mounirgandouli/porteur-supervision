package tn.tukhnanutha.incidents.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.incidents.service.IncidentService;

/**
 * Lit les topics « alertes » et « interventions » (un groupe par topic, offsets validés). Aucune exception ne doit
 * sortir d'un écouteur : un message illisible est journalisé et ignoré.
 */
@Component
@ConditionalOnProperty(prefix = "incidents.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonnesIncidents {

    private static final Logger log = LoggerFactory.getLogger(AbonnesIncidents.class);

    private final IncidentService service;
    private final ObjectMapper objectMapper;

    public AbonnesIncidents(IncidentService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${incidents.kafka.topic-alertes}", groupId = "incident-service-alertes")
    public void alertes(String charge) {
        try {
            service.traiterAlerte(lireAlerte(charge, objectMapper));
        } catch (Exception e) {
            log.error("Alerte ignorée ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    @KafkaListener(topics = "${incidents.kafka.topic-interventions}", groupId = "incident-service-interventions")
    public void interventions(String charge) {
        try {
            service.traiterIntervention(objectMapper.readValue(charge, InterventionRecue.class));
        } catch (Exception e) {
            log.error("Intervention ignorée ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    @KafkaListener(topics = "${incidents.kafka.topic-campagnes}", groupId = "incident-service-campagnes")
    public void campagnes(String charge) {
        try {
            service.traiterCampagne(objectMapper.readValue(charge, CampagneRecue.class));
        } catch (Exception e) {
            log.error("Événement de campagne ignoré ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    /** Lit l'enveloppe {"type", "alerte"} comme les anciens messages où l'alerte était à la racine. */
    static AlerteRecue lireAlerte(String charge, ObjectMapper objectMapper) throws Exception {
        JsonNode racine = objectMapper.readTree(charge);
        JsonNode alerte = racine.has("alerte") ? racine.get("alerte") : racine;
        return objectMapper.treeToValue(alerte, AlerteRecue.class);
    }
}
