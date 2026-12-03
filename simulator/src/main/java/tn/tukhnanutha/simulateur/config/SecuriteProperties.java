package tn.tukhnanutha.simulateur.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Compte de service Keycloak du simulateur (client_credentials), pour appeler le service Parc.
 *
 * @param tokenUri point de délivrance des jetons (adresse interne dans Docker)
 */
@ConfigurationProperties(prefix = "securite")
public record SecuriteProperties(String tokenUri, String clientId, String clientSecret) {
    @Override public String toString() { return "SecuriteProperties[confidentiel]"; }
}
