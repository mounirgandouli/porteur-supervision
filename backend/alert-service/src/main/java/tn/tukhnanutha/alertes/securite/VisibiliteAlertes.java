package tn.tukhnanutha.alertes.securite;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.domaine.Filiale;
import tn.tukhnanutha.alertes.domaine.PerimetreAlertes;

import java.util.Set;
import java.util.stream.Collectors;

/** Périmètre d'alertes d'un utilisateur, d'après ses rôles et l'attribut « filiale » de son jeton. */
@Component
public class VisibiliteAlertes {

    private static final Set<String> ROLES_GLOBAUX = Set.of(
            "ROLE_" + RolesKeycloak.ADMIN, "ROLE_" + RolesKeycloak.OPERATEUR, "ROLE_" + RolesKeycloak.DIRECTION);

    public PerimetreAlertes perimetre(Authentication authentification) {
        if (authentification == null) {
            return PerimetreAlertes.AUCUNE;
        }
        Set<String> roles = authentification.getAuthorities().stream()
                .map(a -> a.getAuthority()).collect(Collectors.toSet());
        if (roles.stream().anyMatch(ROLES_GLOBAUX::contains)) {
            return PerimetreAlertes.TOUT;
        }
        if (roles.contains("ROLE_" + RolesKeycloak.RESPONSABLE_FILIALE)
                && authentification instanceof JwtAuthenticationToken jeton) {
            // un responsable sans filiale (ou avec une filiale inconnue) ne voit rien
            return Filiale.depuis(jeton.getToken().getClaimAsString("filiale"))
                    .map(PerimetreAlertes::filiale)
                    .orElse(PerimetreAlertes.AUCUNE);
        }
        return PerimetreAlertes.AUCUNE;
    }
}
