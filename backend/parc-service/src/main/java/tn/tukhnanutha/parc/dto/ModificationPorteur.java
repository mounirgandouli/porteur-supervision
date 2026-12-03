package tn.tukhnanutha.parc.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.parc.domaine.TypePorteur;

import java.time.LocalDate;

/**
 * Corps de PUT /api/parc/porteurs/{code}. Le code ne change jamais.
 * La position (ville, latitude, longitude, ensemble ou pas du tout) ne peut être corrigée que pour un Porteur
 * PLANIFIE, sans historique ; une fois installé, il ne bouge plus que par un déplacement.
 */
public record ModificationPorteur(
        @NotNull(message = "le type est obligatoire")
        TypePorteur type,
        @NotNull(message = "la date de mise en service prévue est obligatoire")
        LocalDate dateMiseEnServicePrevue,
        @Size(max = 100, message = "la ville fait au plus 100 caractères")
        String ville,
        @DecimalMin(value = "-90", message = "la latitude doit être entre -90 et 90")
        @DecimalMax(value = "90", message = "la latitude doit être entre -90 et 90")
        Double latitude,
        @DecimalMin(value = "-180", message = "la longitude doit être entre -180 et 180")
        @DecimalMax(value = "180", message = "la longitude doit être entre -180 et 180")
        Double longitude
) {
    public boolean avecPosition() {
        return ville != null || latitude != null || longitude != null;
    }

    @AssertTrue(message = "la ville, la latitude et la longitude se donnent ensemble")
    public boolean isPositionComplete() {
        return !avecPosition() || (ville != null && !ville.isBlank() && latitude != null && longitude != null);
    }
}
