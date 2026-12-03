package tn.tukhnanutha.telemetrie.mqtt;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled         false dans les tests pour démarrer sans broker
 * @param topicTelemetrie filtre d'abonnement, + = n'importe quel code de Porteur
 * @param topicPannes     topic des pannes forcées envoyées au simulateur (démonstrations)
 */
@ConfigurationProperties(prefix = "mqtt")
public record MqttProperties(
        boolean enabled,
        String brokerUrl,
        String clientId,
        String topicTelemetrie,
        String topicPannes,
        int qos
) {
}
