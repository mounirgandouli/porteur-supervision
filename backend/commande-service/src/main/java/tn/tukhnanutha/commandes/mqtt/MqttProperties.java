package tn.tukhnanutha.commandes.mqtt;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param topicCommandes topic de publication, {code} remplacé par le code du Porteur
 * @param topicAccuses   filtre d'abonnement aux réponses des Porteurs (+ = n'importe quel Porteur)
 */
@ConfigurationProperties(prefix = "mqtt")
public record MqttProperties(
        boolean enabled,
        String brokerUrl,
        String clientId,
        String topicCommandes,
        String topicAccuses,
        int qos
) {
}
