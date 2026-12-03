package tn.tukhnanutha.rapports.securite;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.rapports.domaine.Filiale;
import tn.tukhnanutha.rapports.domaine.PerimetreRapports;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Périmètre du tableau de bord d'un utilisateur, d'après ses rôles et l'attribut « filiale » de son jeton. */
@Component
public class VisibiliteRapports {

    private static final Set<String> ROLES_GLOBAUX = Set.of("ROLE_" + RolesKeycloak.ADMIN, "ROLE_" + RolesKeycloak.DIRECTION);

    public PerimetreRapports perimetre(Authentication authentification) {
        if (authentification == null) {
            return PerimetreRapports.AUCUN;
        }
        Set<String> roles = authentification.getAuthorities().stream()
                .map(a -> a.getAuthority()).collect(Collectors.toSet());
        if (roles.stream().anyMatch(ROLES_GLOBAUX::contains)) {
            return PerimetreRapports.TOUT;
        }
        if (roles.contains("ROLE_" + RolesKeycloak.RESPONSABLE_FILIALE)
                && authentification instanceof JwtAuthenticationToken jeton) {
            // un responsable sans filiale (ou avec une filiale inconnue) ne voit rien
            return Filiale.depuis(jeton.getToken().getClaimAsString("filiale"))
                    .map(PerimetreRapports::filiale)
                    .orElse(PerimetreRapports.AUCUN);
        }
        return PerimetreRapports.AUCUN;
    }

    /** ADMIN ou DIRECTION : peut consulter l'espace de n'importe quelle filiale. */
    public boolean global(Authentication authentification) {
        return authentification != null && authentification.getAuthorities().stream()
                .anyMatch(a -> ROLES_GLOBAUX.contains(a.getAuthority()));
    }

    /** Filiale d'un responsable (attribut « filiale » du jeton), vide pour les autres rôles. */
    public Optional<Filiale> filialeResponsable(Authentication authentification) {
        if (authentification instanceof JwtAuthenticationToken jeton && authentification.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + RolesKeycloak.RESPONSABLE_FILIALE))) {
            return Filiale.depuis(jeton.getToken().getClaimAsString("filiale"));
        }
        return Optional.empty();
    }
}
