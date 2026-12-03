package tn.tukhnanutha.campagnes.securite;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static tn.tukhnanutha.campagnes.securite.RolesKeycloak.ADMIN;
import static tn.tukhnanutha.campagnes.securite.RolesKeycloak.DIRECTION;
import static tn.tukhnanutha.campagnes.securite.RolesKeycloak.OPERATEUR;
import static tn.tukhnanutha.campagnes.securite.RolesKeycloak.RESPONSABLE_FILIALE;

/**
 * Droits sur les annonceurs et campagnes (BF12) : ADMIN et RESPONSABLE_FILIALE de la filiale TPUB gèrent ; OPERATEUR
 * et DIRECTION lisent ; les autres responsables et le technicien n'ont aucun accès (403).
 */
public final class DroitsCampagnes {

    private DroitsCampagnes() {
    }

    private static boolean a(Authentication auth, String role) {
        return auth != null && auth.isAuthenticated()
                && auth.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_" + role));
    }

    /** Responsable dont l'attribut « filiale » du jeton est TPUB. */
    public static boolean responsableTpub(Authentication auth) {
        return a(auth, RESPONSABLE_FILIALE) && auth instanceof JwtAuthenticationToken jeton
                && "TPUB".equalsIgnoreCase(jeton.getToken().getClaimAsString("filiale"));
    }

    public static boolean gestionnaire(Authentication auth) {
        return a(auth, ADMIN) || responsableTpub(auth);
    }

    public static boolean lecteur(Authentication auth) {
        return gestionnaire(auth) || a(auth, OPERATEUR) || a(auth, DIRECTION);
    }
}
