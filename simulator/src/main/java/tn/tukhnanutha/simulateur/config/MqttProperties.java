package tn.tukhnanutha.simulateur.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param topicTelemetrie topic de publication, {code} remplacé par le code du Porteur
 * @param topicPannes     topic des commandes de panne forcée (démonstrations)
 * @param topicCommandes  commandes à distance reçues (filtre d'abonnement, + = n'importe quel Porteur)
 * @param topicAccuses    réponses aux commandes, {code} remplacé par le code du Porteur
 */
@ConfigurationProperties(prefix = "mqtt")
public record MqttProperties(
        String brokerUrl,
        String clientId,
        String topicTelemetrie,
        String topicPannes,
        String topicCommandes,
        String topicAccuses,
        int qos
) {
}
