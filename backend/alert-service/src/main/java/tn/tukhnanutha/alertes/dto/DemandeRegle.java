package tn.tukhnanutha.alertes.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.domaine.Operateur;
import tn.tukhnanutha.alertes.domaine.Severite;

/** Corps de POST /api/regles et PUT /api/regles/{id}. */
public record DemandeRegle(
        @NotBlank(message = "le nom est obligatoire")
        @Size(max = 100, message = "le nom fait au plus 100 caractères")
        String nom,
        @NotNull(message = "la métrique est obligatoire")
        Metrique metrique,
        @NotNull(message = "l'opérateur est obligatoire")
        Operateur operateur,
        @NotNull(message = "le seuil est obligatoire")
        Double seuil,
        @NotNull(message = "la sévérité est obligatoire")
        Severite severite,
        @NotNull(message = "préciser si la règle est active")
        Boolean active
) {
}
