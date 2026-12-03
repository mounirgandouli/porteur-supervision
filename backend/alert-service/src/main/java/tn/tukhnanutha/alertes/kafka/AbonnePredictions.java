package tn.tukhnanutha.alertes.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.service.AlerteService;

/**
 * Prédictions de l'IA (topic « predictions », BF8) : ouvrent ou résolvent les alertes préventives. Groupe distinct,
 * offsets validés ; au premier démarrage, seules les nouvelles prédictions comptent (auto-offset-reset: latest).
 */
@Component
@ConditionalOnProperty(prefix = "alertes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonnePredictions {

    private static final Logger log = LoggerFactory.getLogger(AbonnePredictions.class);

    private final AlerteService service;
    private final ObjectMapper objectMapper;

    public AbonnePredictions(AlerteService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${alertes.kafka.topic-predictions}", groupId = "alert-service-predictions")
    public void recevoir(String charge) {
        try {
            service.traiterPrediction(objectMapper.readValue(charge, PredictionRecue.class));
        } catch (Exception e) {
            log.warn("Prédiction ignorée : {}", e.getMessage());
        }
    }
}
