package tn.tukhnanutha.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Validation des jetons Keycloak (mêmes réglages que dans les services).
 *
 * @param issuer    émetteur attendu (URL publique de Keycloak)
 * @param jwkSetUri clés publiques du realm (adresse interne dans Docker)
 * @param audience  audience exigée (supervision-api)
 */
@ConfigurationProperties(prefix = "securite")
public record SecuriteProperties(String issuer, String jwkSetUri, String audience) {
}
