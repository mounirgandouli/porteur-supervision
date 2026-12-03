package tn.tukhnanutha.utilisateurs.dto;

import tn.tukhnanutha.utilisateurs.domaine.Compte;

/** Technicien assignable à une intervention (BF7) : ce qu'il faut pour l'afficher et l'assigner, rien de plus. */
public record TechnicienDto(String id, String identifiant, String nom) {

    public static TechnicienDto depuis(Compte c) {
        return new TechnicienDto(c.id(), c.identifiant(), (c.prenom() + " " + c.nom()).trim());
    }
}
