package tn.tukhnanutha.interventions.securite;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Traduit les rôles du realm Keycloak (claim realm_access.roles) en autorités Spring Security ROLE_xxx. */
public final class RolesKeycloak {

    public static final String ADMIN = "ADMIN";
    public static final String OPERATEUR = "OPERATEUR";
    public static final String RESPONSABLE_FILIALE = "RESPONSABLE_FILIALE";
    public static final String TECHNICIEN = "TECHNICIEN";
    public static final String DIRECTION = "DIRECTION";
    /** Compte de service du simulateur. */
    public static final String SIMULATEUR = "SIMULATEUR";

    private RolesKeycloak() {
    }

    public static JwtAuthenticationConverter convertisseur() {
        JwtAuthenticationConverter convertisseur = new JwtAuthenticationConverter();
        convertisseur.setJwtGrantedAuthoritiesConverter(RolesKeycloak::autorites);
        convertisseur.setPrincipalClaimName("preferred_username");
        return convertisseur;
    }

    static Collection<GrantedAuthority> autorites(Jwt jwt) {
        Map<String, Object> realm = jwt.getClaimAsMap("realm_access");
        if (realm == null || !(realm.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream().map(r -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + r)).toList();
    }
}
