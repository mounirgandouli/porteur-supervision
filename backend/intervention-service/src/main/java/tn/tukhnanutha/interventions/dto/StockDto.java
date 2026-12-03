package tn.tukhnanutha.interventions.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.interventions.domaine.MouvementStock;
import tn.tukhnanutha.interventions.domaine.Piece;
import tn.tukhnanutha.interventions.domaine.TypeMouvement;

import java.time.Instant;

/** Contrats de l'API du stock des pièces (propres à l'API REST : rien de tout cela n'est publié sur Kafka). */
public final class StockDto {

    private StockDto() {
    }

    /** Pièce et état de son stock ; « stockBas » : quantité au seuil minimal ou en dessous. */
    public record PieceDto(String reference, String libelle, int quantite, int seuilMinimal, boolean stockBas) {
        public static PieceDto depuis(Piece p) {
            return new PieceDto(p.getReference(), p.getLibelle(), p.getQuantite(), p.getSeuilMinimal(), p.stockBas());
        }
    }

    public record MouvementDto(Long id, Instant date, String pieceReference, int quantite, TypeMouvement type,
                               Long interventionId, String auteur) {
        public static MouvementDto depuis(MouvementStock m) {
            return new MouvementDto(m.getId(), m.getDate(), m.getPieceReference(), m.getQuantite(), m.getType(),
                    m.getInterventionId(), m.getAuteur());
        }
    }

    /** PUT /api/interventions/stock/{reference} : quantité à AJOUTER au stock. */
    public record Reapprovisionnement(@Min(value = 1, message = "La quantité doit être d'au moins 1")
                                      @Max(value = 10000, message = "La quantité est trop grande") int quantite) {
    }

    /** Pièce déclarée par le technicien en terminant une intervention. */
    public record PieceUtilisee(@NotBlank(message = "La référence de la pièce est obligatoire")
                                @Size(max = 40, message = "La référence fait 40 caractères au plus") String reference,
                                @Min(value = 1, message = "La quantité utilisée doit être d'au moins 1")
                                @Max(value = 100, message = "La quantité utilisée est trop grande") int quantite) {
    }
}
