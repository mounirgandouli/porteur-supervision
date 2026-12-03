package tn.tukhnanutha.commandes.kafka;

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
import tn.tukhnanutha.commandes.CommandesProperties;
import tn.tukhnanutha.commandes.dto.CommandeDto;

/**
 * Publie la commande complète en JSON sur le topic « commandes », avec le code du Porteur comme clé :
 * les changements d'un même Porteur restent dans l'ordre.
 */
@Component
@ConditionalOnProperty(prefix = "commandes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurCommandesKafka implements PublicateurCommandes {

    private static final Logger log = LoggerFactory.getLogger(PublicateurCommandesKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PublicateurCommandesKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                     CommandesProperties proprietes) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = proprietes.kafka().topic();
    }

    @Override
    public void publier(CommandeDto commande) {
        try {
            kafka.send(topic, commande.porteurCode(), objectMapper.writeValueAsString(commande))
                    .whenComplete((resultat, erreur) -> {
                        if (erreur != null) {
                            log.error("Commande {} ({}) non publiée : {}", commande.id(), commande.statut(), erreur.getMessage());
                        }
                    });
        } catch (JsonProcessingException e) {
            log.error("Sérialisation impossible de la commande {}", commande.id(), e);
        } catch (RuntimeException e) {
            log.error("Commande {} ({}) non publiée : {}", commande.id(), commande.statut(), e.getMessage());
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "commandes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class ConfigKafka {

        @Bean
        NewTopic topicCommandes(CommandesProperties proprietes) {
            return TopicBuilder.name(proprietes.kafka().topic()).partitions(1).replicas(1).build();
        }
    }
}
