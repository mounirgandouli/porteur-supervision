package tn.tukhnanutha.alertes;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * @param originesAutorisees motifs d'origine autorisés pour l'API REST et le WebSocket (frontend Angular)
 * @param kafka              topics consommés et produits
 */
@ConfigurationProperties(prefix = "alertes")
public record AlertesProperties(
        List<String> originesAutorisees,
        Kafka kafka
) {
    /**
     * @param enabled false dans les tests pour démarrer sans broker
     */
    public record Kafka(boolean enabled, String topicMesures, String topicStatuts, String topicParc,
                        String topicAlertes, String topicInterventions, String topicPredictions) {
    }
}
