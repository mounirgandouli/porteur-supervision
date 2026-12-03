package tn.tukhnanutha.interventions.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.AbstractConsumerSeekAware;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.interventions.service.InterventionService;

import java.util.Map;

/**
 * Suit le statut administratif des Porteurs (topic « parc »), relu depuis le début à chaque démarrage
 * pour reconstruire le registre en mémoire. Groupe distinct : la relecture ne perturbe pas les autres abonnements.
 */
@Component
@ConditionalOnProperty(prefix = "interventions.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneParc extends AbstractConsumerSeekAware {

    private static final Logger log = LoggerFactory.getLogger(AbonneParc.class);

    private final InterventionService service;
    private final ObjectMapper objectMapper;

    public AbonneParc(InterventionService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        super.onPartitionsAssigned(assignments, callback);
        callback.seekToBeginning(assignments.keySet());
        log.info("Relecture du topic parc depuis le début ({} partition(s))", assignments.size());
    }

    @KafkaListener(topics = "${interventions.kafka.topic-parc}", groupId = "intervention-service-parc")
    public void recevoir(String charge) {
        try {
            service.appliquerEvenementParc(objectMapper.readValue(charge, EvenementParc.class));
        } catch (Exception e) {
            log.warn("Événement du parc ignoré : {}", e.getMessage());
        }
    }
}
