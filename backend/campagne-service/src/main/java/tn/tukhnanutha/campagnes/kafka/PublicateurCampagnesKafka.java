package tn.tukhnanutha.campagnes.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publie sur le topic « campagnes » (clé = code du Porteur, pour garder l'ordre début → fin) les extinctions d'écran
 * pendant une campagne, lues par le service Incidents. Pas une outbox atomique (comme le reste du projet) : un échec
 * d'envoi est journalisé.
 */
@Component
@ConditionalOnProperty(prefix = "campagnes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurCampagnesKafka implements PublicateurCampagnes {

    private static final Logger JOURNAL = LoggerFactory.getLogger(PublicateurCampagnesKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;

    public PublicateurCampagnesKafka(KafkaTemplate<String, String> kafka, ObjectMapper json,
                                     @Value("${campagnes.kafka.topic-campagnes:campagnes}") String topic) {
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
    }

    @Override
    public void publier(EvenementInterruption e) {
        try {
            kafka.send(topic, e.porteurCode(), json.writeValueAsString(e)).whenComplete((r, erreur) -> {
                if (erreur != null) {
                    JOURNAL.error("Événement {} de {} non publié : {}", e.type(), e.porteurCode(), erreur.getMessage());
                }
            });
        } catch (JsonProcessingException ex) {
            JOURNAL.error("Sérialisation impossible de l'événement {} de {}", e.type(), e.porteurCode(), ex);
        } catch (RuntimeException ex) {
            JOURNAL.error("Événement {} de {} non publié : {}", e.type(), e.porteurCode(), ex.getMessage());
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "campagnes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class ConfigKafka {

        @Bean
        NewTopic topicCampagnes(@Value("${campagnes.kafka.topic-campagnes:campagnes}") String topic) {
            return TopicBuilder.name(topic).partitions(1).replicas(1).build();
        }
    }
}
