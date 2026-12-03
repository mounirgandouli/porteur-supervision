package tn.tukhnanutha.interventions.dto;

import tn.tukhnanutha.interventions.domaine.ActionEquipement;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.EvenementEquipement;

import java.time.Instant;

/** Événement du journal d'équipement tel que l'API l'expose (jamais l'entité JPA). */
public record EquipementDto(Long id, String porteurCode, DomaineControle domaine, ActionEquipement action,
                            String reference, String numeroSerie, String referencePrecedente, String seriePrecedente,
                            Instant dateEvenement, Long interventionId, String acteur) {

    public static EquipementDto depuis(EvenementEquipement e) {
        return new EquipementDto(e.getId(), e.getPorteurCode(), e.getDomaine(), e.getAction(), e.getReference(),
                e.getNumeroSerie(), e.getReferencePrecedente(), e.getSeriePrecedente(), e.getDateEvenement(),
                e.getInterventionId(), e.getActeur());
    }
}
