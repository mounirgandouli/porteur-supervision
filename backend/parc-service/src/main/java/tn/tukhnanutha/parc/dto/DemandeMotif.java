package tn.tukhnanutha.parc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corps des actions qui exigent une justification : mise en maintenance, retrait. */
public record DemandeMotif(
        @NotBlank(message = "le motif est obligatoire")
        @Size(max = 500, message = "le motif fait au plus 500 caractères")
        String motif
) {
}
