package tn.tukhnanutha.simulateur.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Publie les pannes sur Kafka sans bloquer le tick : un échec d'envoi est seulement journalisé. */
@Component
@ConditionalOnProperty(prefix = "pannes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurPannesKafka implements PublicationPannes {

    private static final Logger log = LoggerFactory.getLogger(PublicateurPannesKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PublicateurPannesKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                  @Value("${pannes.kafka.topic:pannes}") String topic) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    @Override
    public void publier(EvenementPanne evenement) {
        try {
            kafka.send(topic, evenement.porteurCode(), objectMapper.writeValueAsString(evenement))
                    .whenComplete((r, e) -> {
                        if (e != null) {
                            log.warn("Panne non publiée sur {} : {}", topic, e.getMessage());
                        }
                    });
        } catch (Exception e) {
            log.warn("Panne non publiée sur {} : {}", topic, e.getMessage());
        }
    }
}
