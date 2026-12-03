package tn.tukhnanutha.parc.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Corps de POST /api/parc/porteurs/{code}/deplacements. */
public record DemandeDeplacement(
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
        @NotBlank(message = "le motif du déplacement est obligatoire")
        @Size(max = 500, message = "le motif fait au plus 500 caractères")
        String motif
) {
}
