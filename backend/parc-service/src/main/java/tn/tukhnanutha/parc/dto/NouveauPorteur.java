package tn.tukhnanutha.parc.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.parc.domaine.TypePorteur;

import java.time.LocalDate;

/** Corps de POST /api/parc/porteurs. Le code est mis en majuscules à l'enregistrement. */
public record NouveauPorteur(
        @NotBlank(message = "le code est obligatoire")
        @Pattern(regexp = "(?i)[A-Z0-9][A-Z0-9-]{2,31}",
                message = "le code doit faire 3 à 32 caractères : lettres, chiffres et tirets (ex. TN-SOU-004)")
        String code,
        @NotNull(message = "le type est obligatoire")
        TypePorteur type,
        @NotBlank(message = "la ville est obligatoire")
        @Size(max = 100, message = "la ville fait au plus 100 caractères")
        String ville,
        @NotNull(message = "la latitude est obligatoire")
        @DecimalMin(value = "-90", message = "la latitude doit être entre -90 et 90")
        @DecimalMax(value = "90", message = "la latitude doit être entre -90 et 90")
        Double latitude,
        @NotNull(message = "la longitude est obligatoire")
        @DecimalMin(value = "-180", message = "la longitude doit être entre -180 et 180")
        @DecimalMax(value = "180", message = "la longitude doit être entre -180 et 180")
        Double longitude,
        @NotNull(message = "la date de mise en service prévue est obligatoire")
        LocalDate dateMiseEnServicePrevue
) {
}
