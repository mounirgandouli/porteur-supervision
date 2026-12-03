package tn.tukhnanutha.incidents.kafka;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tn.tukhnanutha.incidents.domaine.StatutIntervention;

/**
 * Sous-ensemble de l'intervention publiée par le service Interventions sur le topic « interventions »
 * (intervention-service : InterventionDto). Toute modification de ce contrat doit être faite des deux côtés.
 *
 * @param incidentId incident d'origine (BF11), null pour une intervention qui n'en vient pas
 * @param createur   compte qui a créé l'intervention : auteur de l'acquittement implicite de l'incident
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InterventionRecue(
        Long id,
        String porteurCode,
        Long incidentId,
        String technicien,
        StatutIntervention statut,
        String createur
) {
}
