package tn.tukhnanutha.telemetrie.diffusion;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled      false dans les tests pour démarrer sans broker
 * @param topicMesures topic de chaque mesure acceptée
 * @param topicStatuts topic des changements de statut technique
 * @param topicAlertes topic lu : alertes du service Alertes, dont on déduit le statut DEGRADE
 */
@ConfigurationProperties(prefix = "supervision.kafka")
public record DiffusionKafkaProperties(
        boolean enabled,
        String topicMesures,
        String topicStatuts,
        String topicAlertes
) {
}
