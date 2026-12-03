package tn.tukhnanutha.alertes.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.service.AlerteService;

/** Évalue les règles sur chaque mesure et chaque changement de statut publiés par le service Télémétrie. */
@Component
@ConditionalOnProperty(prefix = "alertes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneSupervision {

    private static final Logger log = LoggerFactory.getLogger(AbonneSupervision.class);

    private final AlerteService service;
    private final ObjectMapper objectMapper;

    public AbonneSupervision(AlerteService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${alertes.kafka.topic-mesures}")
    public void recevoirMesure(String charge) {
        try {
            service.traiterMesure(objectMapper.readValue(charge, MesureRecue.class));
        } catch (Exception e) {
            // Un message illisible ne doit pas bloquer la suite du topic.
            log.warn("Mesure ignorée : {}", e.getMessage());
        }
    }

    @KafkaListener(topics = "${alertes.kafka.topic-statuts}")
    public void recevoirStatut(String charge) {
        try {
            service.traiterStatut(objectMapper.readValue(charge, ChangementStatut.class));
        } catch (Exception e) {
            log.warn("Changement de statut ignoré : {}", e.getMessage());
        }
    }
}
