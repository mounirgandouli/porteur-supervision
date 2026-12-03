package tn.tukhnanutha.utilisateurs.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

/** Corps de POST /api/utilisateurs. Le mot de passe n'est pas saisi : il est généré, temporaire. */
public record NouvelUtilisateur(
        @NotBlank(message = "l'identifiant est obligatoire")
        // Majuscules acceptées à la saisie : l'identifiant est enregistré en minuscules (comme le fait Keycloak).
        @Pattern(regexp = "(?i)[a-z0-9][a-z0-9._-]{2,49}",
                message = "l'identifiant fait 3 à 50 caractères : lettres sans accent, chiffres, point, tiret, souligné")
        String identifiant,
        @NotBlank(message = "le prénom est obligatoire")
        @Size(max = 100, message = "le prénom fait au plus 100 caractères")
        String prenom,
        @NotBlank(message = "le nom est obligatoire")
        @Size(max = 100, message = "le nom fait au plus 100 caractères")
        String nom,
        @NotBlank(message = "l'email est obligatoire")
        @Email(message = "l'email n'est pas valide")
        @Size(max = 255, message = "l'email fait au plus 255 caractères")
        String email,
        @NotNull(message = "le rôle est obligatoire")
        RoleMetier role,
        /** Obligatoire pour un RESPONSABLE_FILIALE, ignorée sinon. */
        Filiale filiale
) {
}
