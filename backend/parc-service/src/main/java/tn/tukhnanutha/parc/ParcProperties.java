package tn.tukhnanutha.parc;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * @param corsOrigines origines autorisées à appeler l'API (frontend Angular)
 * @param kafka        publication des événements du parc
 */
@ConfigurationProperties(prefix = "parc")
public record ParcProperties(
        List<String> corsOrigines,
        Kafka kafka
) {
    /**
     * @param enabled false dans les tests pour démarrer sans broker
     * @param topic   topic des événements du parc, partagé avec le service Télémétrie
     */
    public record Kafka(boolean enabled, String topic) {
    }
}
