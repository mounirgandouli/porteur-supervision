package tn.tukhnanutha.interventions.securite;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Validation des jetons Keycloak.
 *
 * @param issuer    émetteur attendu (URL publique de Keycloak, identique dans et hors Docker)
 * @param jwkSetUri clés publiques du realm (adresse interne dans Docker : http://keycloak:8080/...)
 * @param audience  audience exigée dans le jeton (supervision-api)
 */
@ConfigurationProperties(prefix = "securite")
public record SecuriteProperties(String issuer, String jwkSetUri, String audience) {
}
