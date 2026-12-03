package tn.tukhnanutha.utilisateurs.dto;

import jakarta.validation.constraints.NotNull;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

/** Corps de PUT /api/utilisateurs/{id} : rôle et filiale (identité et email ne changent pas ici). */
public record ModificationRole(
        @NotNull(message = "le rôle est obligatoire")
        RoleMetier role,
        /** Obligatoire pour un RESPONSABLE_FILIALE, ignorée sinon. */
        Filiale filiale
) {
}
