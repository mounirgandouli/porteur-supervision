package tn.tukhnanutha.commandes;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * @param delaiAccuse      délai maximal entre l'envoi et l'accusé du Porteur (au-delà : EXPIREE)
 * @param delaiExecution   délai maximal entre l'accusé et le résultat (au-delà : EXPIREE)
 * @param telemetrieUrl    service Télémétrie, qui connaît le type et l'état courant de chaque Porteur
 */
@ConfigurationProperties(prefix = "commandes")
public record CommandesProperties(
        Duration delaiAccuse,
        Duration delaiExecution,
        String telemetrieUrl,
        Kafka kafka,
        List<String> originesAutorisees
) {
    public record Kafka(boolean enabled, String topic) {
    }
}
