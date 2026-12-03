package tn.tukhnanutha.utilisateurs.dto;

import tn.tukhnanutha.utilisateurs.domaine.Compte;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

import java.time.Instant;

/** Compte exposé par l'API (jamais de mot de passe). */
public record UtilisateurDto(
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
    public static UtilisateurDto depuis(Compte c) {
        return new UtilisateurDto(c.id(), c.identifiant(), c.prenom(), c.nom(), c.email(), c.actif(), c.role(),
                c.filiale(), c.creeLe());
    }
}
