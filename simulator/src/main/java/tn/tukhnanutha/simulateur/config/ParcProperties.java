package tn.tukhnanutha.simulateur.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param url                       adresse du service Parc (variable d'environnement PARC_URL)
 * @param periodeSynchronisationMs  période de relecture du registre du parc
 */
@ConfigurationProperties(prefix = "parc")
public record ParcProperties(
        String url,
        long periodeSynchronisationMs
) {
}
