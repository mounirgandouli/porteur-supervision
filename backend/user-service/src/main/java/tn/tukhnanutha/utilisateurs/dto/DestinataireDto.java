package tn.tukhnanutha.utilisateurs.dto;

import tn.tukhnanutha.utilisateurs.domaine.Compte;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

/** Destinataire d'une notification (BF11) : ce qu'il faut pour écrire à la personne, rien de plus. */
public record DestinataireDto(String identifiant, String nom, String email, RoleMetier role, Filiale filiale) {

    public static DestinataireDto depuis(Compte c) {
        return new DestinataireDto(c.identifiant(), (c.prenom() + " " + c.nom()).trim(), c.email(), c.role(), c.filiale());
    }
}
