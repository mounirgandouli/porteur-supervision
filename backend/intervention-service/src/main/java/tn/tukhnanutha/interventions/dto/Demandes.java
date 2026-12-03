package tn.tukhnanutha.interventions.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.ResultatControle;
import tn.tukhnanutha.interventions.dto.StockDto.PieceUtilisee;

import java.util.List;
import java.util.Map;

/** Corps des actions sur une intervention existante. */
public final class Demandes {

    private Demandes() {
    }

    /** PUT /api/interventions/{id}/technicien */
    public record Assignation(@NotBlank(message = "Le technicien est obligatoire") String technicien) {
    }

    /** POST /api/interventions/{id}/terminer ; la longueur minimale est vérifiée par Intervention.terminer. */
    public record Fin(@Size(max = 4000, message = "Le rapport fait 4000 caractères au plus") String rapport,
                      Map<DomaineControle, ResultatControle> resultatsControle,
                      @Valid Map<DomaineControle, PieceRemplaceeDemande> piecesRemplacees,
                      /** Pièces de rechange consommées (référence + quantité) : le stock baisse à la fin de l'intervention. */
                      @Valid @Size(max = 20, message = "20 pièces au plus par intervention") List<PieceUtilisee> piecesUtilisees) {
    }

    public record PieceRemplaceeDemande(@NotBlank @Size(max = 100) String reference,
                                        @NotBlank @Size(max = 120) String numeroSerie) {}

    public record NouvelEquipement(@NotBlank @Size(max = 32) String porteurCode, DomaineControle domaine,
                                   @NotBlank @Size(max = 100) String reference,
                                   @NotBlank @Size(max = 120) String numeroSerie) {}

    /** POST /api/interventions/{id}/annuler (motif facultatif). */
    public record Annulation(@Size(max = 500, message = "Le motif fait 500 caractères au plus") String motif) {
    }
}
