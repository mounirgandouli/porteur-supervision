package tn.tukhnanutha.telemetrie.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * @param delaiHorsLigne  durée sans message au-delà de laquelle un Porteur passe HORS_LIGNE
 * @param corsOrigines    origines autorisées à appeler l'API (frontend Angular)
 */
@ConfigurationProperties(prefix = "supervision")
public record SupervisionProperties(
        Duration delaiHorsLigne,
        List<String> corsOrigines
) {
}
