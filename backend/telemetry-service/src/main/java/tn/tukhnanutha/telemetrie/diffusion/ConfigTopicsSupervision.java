package tn.tukhnanutha.telemetrie.diffusion;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@ConditionalOnProperty(prefix = "supervision.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ConfigTopicsSupervision {

    @Bean
    public NewTopic topicMesures(DiffusionKafkaProperties proprietes) {
        return TopicBuilder.name(proprietes.topicMesures()).partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic topicStatuts(DiffusionKafkaProperties proprietes) {
        return TopicBuilder.name(proprietes.topicStatuts()).partitions(1).replicas(1).build();
    }
}
