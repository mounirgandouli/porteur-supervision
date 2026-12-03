package tn.tukhnanutha.interventions.dto;

import tn.tukhnanutha.interventions.domaine.Intervention;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.NatureIntervention;
import tn.tukhnanutha.interventions.domaine.Priorite;
import tn.tukhnanutha.interventions.domaine.ResultatControle;
import tn.tukhnanutha.interventions.domaine.PieceRemplacee;
import tn.tukhnanutha.interventions.domaine.StatutIntervention;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/** Intervention telle qu'exposée par l'API et publiée sur le topic Kafka « interventions ». */
public record InterventionDto(
        Long id,
        String porteurCode,
        Long alerteId,
        /** Incident d'origine (BF11), ou null. */
        Long incidentId,
        String alerteMetrique,
        Long commandeId,
        String titre,
        String description,
        Priorite priorite,
        String technicien,
        String technicienNom,
        LocalDate datePrevue,
        StatutIntervention statut,
        Instant creeLe,
        String createur,
        Instant dateDebut,
        Instant dateFin,
        String rapport,
        String motifAnnulation,
        NatureIntervention nature,
        Set<DomaineControle> domainesControle,
        Map<DomaineControle, ResultatControle> resultatsControle,
        Map<DomaineControle, PieceRemplacee> piecesRemplacees,
        boolean remplacementPlanifie
) {
    public static InterventionDto depuis(Intervention i) {
        return new InterventionDto(i.getId(), i.getPorteurCode(), i.getAlerteId(), i.getIncidentId(), i.getAlerteMetrique(), i.getCommandeId(),
                i.getTitre(), i.getDescription(), i.getPriorite(), i.getTechnicien(), i.getTechnicienNom(),
                i.getDatePrevue(), i.getStatut(), i.getCreeLe(), i.getCreateur(), i.getDateDebut(), i.getDateFin(),
                i.getRapport(), i.getMotifAnnulation(), i.getNature(), i.getDomainesControle(), i.getResultatsControle(),
                i.getPiecesRemplacees(), i.isRemplacementPlanifie());
    }
}
