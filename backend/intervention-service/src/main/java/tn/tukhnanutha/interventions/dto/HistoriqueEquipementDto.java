package tn.tukhnanutha.interventions.dto;

import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.EtatSuiviEquipement;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement;

import java.time.Instant;
import java.util.List;

/** Historique d'un équipement logique identifié par le Porteur et le domaine contrôlé. */
public record HistoriqueEquipementDto(
        String porteurCode,
        DomaineControle domaine,
        String referenceInstallee,
        String numeroSerieInstalle,
        Instant dateInstallation,
        int signalements,
        int reparationsNecessaires,
        Instant dernierSignalement,
        boolean remplacementRecommande,
        String recommandation,
        EtatSuiviEquipement etatSuivi,
        Long interventionSuiviId,
        List<EvenementEquipement> historique,
        /** false : des contrôles existent mais aucune pièce n'a été inventoriée pour ce Porteur et ce domaine. */
        boolean inventorie
) {
    public record EvenementEquipement(Long interventionId, Instant date, String action, String resultat, String rapport,
                                      String referencePiece, String numeroSerie,
                                      String referencePrecedente, String numeroSeriePrecedent) {}

    public static HistoriqueEquipementDto depuis(SuiviEquipement.Historique h) {
        return new HistoriqueEquipementDto(h.porteurCode(), h.domaine(), h.referenceInstallee(), h.numeroSerieInstalle(),
                h.dateInstallation(), h.signalements(), h.reparationsNecessaires(), h.dernierSignalement(),
                h.remplacementRecommande(), h.recommandation(), h.etatSuivi(), h.interventionSuiviId(),
                h.journal().stream().map(e -> new EvenementEquipement(e.interventionId(), e.date(), e.action(),
                        e.resultat(), e.rapport(), e.referencePiece(), e.numeroSerie(), e.referencePrecedente(),
                        e.numeroSeriePrecedent())).toList(),
                h.inventorie());
    }
}
