package tn.tukhnanutha.telemetrie.securite;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Compte de service du service Campagnes (BF12) : rôle technique DIFFUSION_CAMPAGNES, client « campagne-service » et
 * identifiant de compte exacts. Il ne sert qu'à changer le contenu d'un écran et à lire l'état d'un Porteur.
 */
public final class CompteServiceCampagnes {

    public static final String ROLE = "DIFFUSION_CAMPAGNES";

    private CompteServiceCampagnes() {
    }

    public static boolean est(Authentication auth) {
        return auth instanceof JwtAuthenticationToken jeton
                && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + ROLE))
                && "campagne-service".equals(jeton.getToken().getClaimAsString("azp"))
                && "service-account-campagne-service".equals(jeton.getToken().getClaimAsString("preferred_username"));
    }
}
