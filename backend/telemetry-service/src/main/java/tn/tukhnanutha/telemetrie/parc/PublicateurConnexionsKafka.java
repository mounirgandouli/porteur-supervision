package tn.tukhnanutha.telemetrie.parc;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurConnexionsKafka implements PublicateurConnexions {

    private static final Logger log = LoggerFactory.getLogger(PublicateurConnexionsKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PublicateurConnexionsKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                      ParcKafkaProperties proprietes) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = proprietes.topic();
    }

    @Override
    public void publier(EvenementParc evenement) {
        try {
            String charge = objectMapper.writeValueAsString(evenement);
            kafka.send(topic, evenement.porteurCode(), charge).whenComplete((resultat, erreur) -> {
                if (erreur != null) {
                    log.error("{} de {} non publié : {}", evenement.type(), evenement.porteurCode(), erreur.getMessage());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Sérialisation impossible de {} pour {}", evenement.type(), evenement.porteurCode(), e);
        } catch (RuntimeException e) {
            log.error("{} de {} non publié : {}", evenement.type(), evenement.porteurCode(), e.getMessage());
        }
    }
}
