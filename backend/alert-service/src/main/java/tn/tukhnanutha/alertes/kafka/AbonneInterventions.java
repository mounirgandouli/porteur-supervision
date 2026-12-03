package tn.tukhnanutha.alertes.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.service.AlerteService;

/**
 * Fin des interventions (topic « interventions ») : l'alerte liée sera résolue dès que la mesure suivante
 * confirme que le problème a disparu. Groupe distinct, offsets validés : chaque fin n'est traitée qu'une fois.
 */
@Component
@ConditionalOnProperty(prefix = "alertes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneInterventions {

    private static final Logger log = LoggerFactory.getLogger(AbonneInterventions.class);

    private final AlerteService service;
    private final ObjectMapper objectMapper;

    public AbonneInterventions(AlerteService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${alertes.kafka.topic-interventions}", groupId = "alert-service-interventions")
    public void recevoir(String charge) {
        try {
            service.appliquerIntervention(objectMapper.readValue(charge, InterventionRecue.class));
        } catch (Exception e) {
            log.warn("Intervention ignorée : {}", e.getMessage());
        }
    }
}
