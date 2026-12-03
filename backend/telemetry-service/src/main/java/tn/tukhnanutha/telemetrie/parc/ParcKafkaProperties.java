package tn.tukhnanutha.telemetrie.parc;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled false dans les tests pour démarrer sans broker
 * @param topic   topic des événements du parc
 */
@ConfigurationProperties(prefix = "parc.kafka")
public record ParcKafkaProperties(
        boolean enabled,
        String topic
) {
}
