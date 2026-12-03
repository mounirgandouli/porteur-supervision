package tn.tukhnanutha.alertes.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import tn.tukhnanutha.alertes.AlertesProperties;

@Configuration
@ConditionalOnProperty(prefix = "alertes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ConfigKafka {

    @Bean
    public NewTopic topicAlertes(AlertesProperties proprietes) {
        return TopicBuilder.name(proprietes.kafka().topicAlertes()).partitions(1).replicas(1).build();
    }

    /** Publié par le service IA (BF8) ; créé ici aussi pour que l'abonnement trouve le topic dès le démarrage. */
    @Bean
    public NewTopic topicPredictions(AlertesProperties proprietes) {
        return TopicBuilder.name(proprietes.kafka().topicPredictions()).partitions(1).replicas(1).build();
    }
}
