package tn.tukhnanutha.interventions.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.interventions.domaine.Priorite;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.NatureIntervention;

import java.time.LocalDate;
import java.util.Set;

/**
 * Corps de POST /api/interventions. alerteId, commandeId et incidentId sont facultatifs (création depuis une alerte,
 * une commande échouée ou un incident), comme le technicien (assignable ensuite).
 */
public record NouvelleIntervention(
        @NotBlank(message = "Le code du Porteur est obligatoire") String porteurCode,
        Long alerteId,
        Long commandeId,
        @NotBlank(message = "Le titre est obligatoire")
        @Size(max = 120, message = "Le titre fait 120 caractères au plus") String titre,
        @Size(max = 2000, message = "La description fait 2000 caractères au plus") String description,
        @NotNull(message = "La priorité est obligatoire") Priorite priorite,
        String technicien,
        @NotNull(message = "La date prévue est obligatoire") LocalDate datePrevue,
        NatureIntervention nature,
        Set<DomaineControle> domainesControle,
        boolean remplacementPlanifie,
        /** Incident (BF11) d'origine : le service Incidents le passe « En intervention » en lisant le topic. */
        Long incidentId
) {
    public NouvelleIntervention {
        nature = nature == null ? NatureIntervention.CORRECTIVE : nature;
        domainesControle = domainesControle == null ? Set.of() : Set.copyOf(domainesControle);
    }
}
