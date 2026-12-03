package tn.tukhnanutha.interventions.securite;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.interventions.domaine.Filiale;
import tn.tukhnanutha.interventions.domaine.PerimetreInterventions;

import java.util.Set;
import java.util.stream.Collectors;

/** Périmètre d'interventions d'un utilisateur, d'après ses rôles, son identifiant et l'attribut « filiale » du jeton. */
@Component
public class VisibiliteInterventions {

    private static final Set<String> ROLES_GLOBAUX = Set.of(
            "ROLE_" + RolesKeycloak.ADMIN, "ROLE_" + RolesKeycloak.OPERATEUR, "ROLE_" + RolesKeycloak.DIRECTION);

    public PerimetreInterventions perimetre(Authentication authentification) {
        if (authentification == null) {
            return PerimetreInterventions.AUCUNE;
        }
        Set<String> roles = authentification.getAuthorities().stream()
                .map(a -> a.getAuthority()).collect(Collectors.toSet());
        if (roles.stream().anyMatch(ROLES_GLOBAUX::contains)) {
            return PerimetreInterventions.TOUT;
        }
        if (roles.contains("ROLE_" + RolesKeycloak.TECHNICIEN)) {
            return PerimetreInterventions.technicien(authentification.getName());
        }
        if (roles.contains("ROLE_" + RolesKeycloak.RESPONSABLE_FILIALE)
                && authentification instanceof JwtAuthenticationToken jeton) {
            // un responsable sans filiale (ou avec une filiale inconnue) ne voit rien
            return Filiale.depuis(jeton.getToken().getClaimAsString("filiale"))
                    .map(PerimetreInterventions::filiale)
                    .orElse(PerimetreInterventions.AUCUNE);
        }
        return PerimetreInterventions.AUCUNE;
    }
}
