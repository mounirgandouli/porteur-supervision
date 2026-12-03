package tn.tukhnanutha.utilisateurs.domaine;

import java.time.Instant;

/**
 * Compte utilisateur tel que vu par l'application (copie de Keycloak, qui fait foi).
 *
 * @param id      identifiant Keycloak (claim « sub » des jetons)
 * @param role    rôle métier, ou null si le compte n'en a pas (créé à la main dans la console Keycloak)
 * @param filiale seulement pour un RESPONSABLE_FILIALE
 */
public record Compte(
        String id,
        String identifiant,
        String prenom,
        String nom,
        String email,
        boolean actif,
        RoleMetier role,
        Filiale filiale,
        Instant creeLe
) {
}
