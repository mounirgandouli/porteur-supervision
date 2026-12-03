package tn.tukhnanutha.parc.evenement;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.parc.ParcProperties;

/** Publie les événements en JSON sur le topic « parc », avec le code du Porteur comme clé (ordre garanti par Porteur). */
@Component
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurKafka implements PublicateurEvenements {

    private static final Logger log = LoggerFactory.getLogger(PublicateurKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PublicateurKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper, ParcProperties proprietes) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = proprietes.kafka().topic();
    }

    @Override
    public void publier(EvenementParc evenement) {
        try {
            String charge = objectMapper.writeValueAsString(evenement);
            kafka.send(topic, evenement.porteurCode(), charge).whenComplete((resultat, erreur) -> {
                if (erreur != null) {
                    log.error("Événement {} de {} non publié : {}",
                            evenement.type(), evenement.porteurCode(), erreur.getMessage());
                } else {
                    log.info("Événement {} publié pour {}", evenement.type(), evenement.porteurCode());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Sérialisation impossible de l'événement {} de {}", evenement.type(), evenement.porteurCode(), e);
        } catch (RuntimeException e) {
            // Broker injoignable au-delà de max.block.ms : la modification en base est déjà validée.
            log.error("Événement {} de {} non publié : {}", evenement.type(), evenement.porteurCode(), e.getMessage());
        }
    }
}
