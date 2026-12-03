package tn.tukhnanutha.utilisateurs.annuaire;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Accès à l'API d'administration de Keycloak avec le compte de service « gestion-utilisateurs »
 * (droits limités : gestion des utilisateurs et lecture des rôles du realm, rien d'autre).
 *
 * @param url Keycloak (adresse interne dans Docker : http://keycloak:8080)
 */
@ConfigurationProperties(prefix = "annuaire")
public record AnnuaireProperties(String url, String realm, String clientId, String clientSecret) {
}
