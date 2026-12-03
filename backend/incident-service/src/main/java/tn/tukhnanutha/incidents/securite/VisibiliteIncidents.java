package tn.tukhnanutha.incidents.securite;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.incidents.domaine.Filiale;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.domaine.PerimetreIncidents;

import java.util.Set;
import java.util.stream.Collectors;

/** Périmètre d'incidents d'un utilisateur, d'après ses rôles, son identifiant et l'attribut « filiale » du jeton. */
@Component
public class VisibiliteIncidents {

    private static final Set<String> ROLES_GLOBAUX = Set.of(
            "ROLE_" + RolesKeycloak.ADMIN, "ROLE_" + RolesKeycloak.OPERATEUR, "ROLE_" + RolesKeycloak.DIRECTION);

    /**
     * Cet utilisateur connecté est-il destinataire de la notification d'un palier ? Rappel : opérateurs ; niveau 1 :
     * responsables de la filiale TPOT ; niveau 2 : Direction.
     */
    public boolean estDestinataire(Authentication authentification, NiveauEscalade niveau) {
        if (authentification == null) {
            return false;
        }
        Set<String> roles = authentification.getAuthorities().stream()
                .map(a -> a.getAuthority()).collect(Collectors.toSet());
        return switch (niveau) {
            case RAPPEL -> roles.contains("ROLE_" + RolesKeycloak.OPERATEUR);
            case ESCALADE_2 -> roles.contains("ROLE_" + RolesKeycloak.DIRECTION);
            case ESCALADE_1 -> roles.contains("ROLE_" + RolesKeycloak.RESPONSABLE_FILIALE)
                    && authentification instanceof JwtAuthenticationToken jeton
                    && Filiale.TPOT == Filiale.depuis(jeton.getToken().getClaimAsString("filiale")).orElse(null);
        };
    }

    public PerimetreIncidents perimetre(Authentication authentification) {
        if (authentification == null) {
            return PerimetreIncidents.AUCUNE;
        }
        Set<String> roles = authentification.getAuthorities().stream()
                .map(a -> a.getAuthority()).collect(Collectors.toSet());
        if (roles.stream().anyMatch(ROLES_GLOBAUX::contains)) {
            return PerimetreIncidents.TOUT;
        }
        if (roles.contains("ROLE_" + RolesKeycloak.TECHNICIEN)) {
            return PerimetreIncidents.technicien(authentification.getName());
        }
        if (roles.contains("ROLE_" + RolesKeycloak.RESPONSABLE_FILIALE)
                && authentification instanceof JwtAuthenticationToken jeton) {
            // un responsable sans filiale (ou avec une filiale inconnue) ne voit rien ; TPOT voit tout
            return Filiale.depuis(jeton.getToken().getClaimAsString("filiale"))
                    .map(PerimetreIncidents::filiale)
                    .orElse(PerimetreIncidents.AUCUNE);
        }
        return PerimetreIncidents.AUCUNE;
    }
}
