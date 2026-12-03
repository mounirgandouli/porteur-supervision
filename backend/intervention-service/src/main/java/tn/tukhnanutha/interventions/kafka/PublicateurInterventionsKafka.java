package tn.tukhnanutha.interventions.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.interventions.InterventionsProperties;
import tn.tukhnanutha.interventions.dto.InterventionDto;

/**
 * Publie l'intervention complète en JSON sur le topic « interventions », avec le code du Porteur comme clé :
 * les changements d'un même Porteur restent dans l'ordre. Lu par le service Alertes (résolution de l'alerte liée)
 * et par le simulateur (réparation du Porteur à la fin de l'intervention).
 */
@Component
@ConditionalOnProperty(prefix = "interventions.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurInterventionsKafka implements PublicateurInterventions {

    private static final Logger log = LoggerFactory.getLogger(PublicateurInterventionsKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PublicateurInterventionsKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                         InterventionsProperties proprietes) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = proprietes.kafka().topicInterventions();
    }

    @Override
    public void publier(InterventionDto intervention) {
        try {
            kafka.send(topic, intervention.porteurCode(), objectMapper.writeValueAsString(intervention))
                    .whenComplete((resultat, erreur) -> {
                        if (erreur != null) {
                            log.error("Intervention {} ({}) non publiée : {}", intervention.id(), intervention.statut(),
                                    erreur.getMessage());
                        }
                    });
        } catch (JsonProcessingException e) {
            log.error("Sérialisation impossible de l'intervention {}", intervention.id(), e);
        } catch (RuntimeException e) {
            log.error("Intervention {} ({}) non publiée : {}", intervention.id(), intervention.statut(), e.getMessage());
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "interventions.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class ConfigKafka {

        @Bean
        NewTopic topicInterventions(InterventionsProperties proprietes) {
            return TopicBuilder.name(proprietes.kafka().topicInterventions()).partitions(1).replicas(1).build();
        }
    }
}
