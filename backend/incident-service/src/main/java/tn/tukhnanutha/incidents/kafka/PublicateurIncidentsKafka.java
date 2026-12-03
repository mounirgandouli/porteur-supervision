package tn.tukhnanutha.incidents.kafka;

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
import tn.tukhnanutha.incidents.IncidentsProperties;
import tn.tukhnanutha.incidents.dto.IncidentDto;

/**
 * Publie l'incident complet en JSON sur le topic « incidents », avec son numéro comme clé : les changements d'un même
 * incident restent dans l'ordre. Lu par le service Rapports (indicateurs SLA).
 */
@Component
@ConditionalOnProperty(prefix = "incidents.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurIncidentsKafka implements PublicateurIncidents {

    private static final Logger log = LoggerFactory.getLogger(PublicateurIncidentsKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PublicateurIncidentsKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                     IncidentsProperties proprietes) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = proprietes.kafka().topicIncidents();
    }

    @Override
    public void publier(IncidentDto incident) {
        try {
            kafka.send(topic, incident.numero(), objectMapper.writeValueAsString(incident))
                    .whenComplete((resultat, erreur) -> {
                        if (erreur != null) {
                            log.error("Incident {} ({}) non publié : {}", incident.numero(), incident.statut(), erreur.getMessage());
                        }
                    });
        } catch (JsonProcessingException e) {
            log.error("Sérialisation impossible de l'incident {}", incident.numero(), e);
        } catch (RuntimeException e) {
            log.error("Incident {} ({}) non publié : {}", incident.numero(), incident.statut(), e.getMessage());
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "incidents.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class ConfigKafka {

        @Bean
        NewTopic topicIncidents(IncidentsProperties proprietes) {
            return TopicBuilder.name(proprietes.kafka().topicIncidents()).partitions(1).replicas(1).build();
        }
    }
}
