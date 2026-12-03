package tn.tukhnanutha.interventions.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Identification de la pièce neuve montée pendant une intervention. */
@Embeddable
public class PieceRemplacee {
    @Column(name = "reference_piece", length = 100, nullable = false)
    private String reference;
    @Column(name = "numero_serie", length = 120, nullable = false)
    private String numeroSerie;

    protected PieceRemplacee() {}

    public PieceRemplacee(String reference, String numeroSerie) {
        if (reference == null || reference.isBlank() || reference.length() > 100
                || numeroSerie == null || numeroSerie.isBlank() || numeroSerie.length() > 120) {
            throw new OperationRefuseeException("La référence et le numéro de série de la pièce remplacée sont obligatoires");
        }
        this.reference = reference.trim();
        this.numeroSerie = numeroSerie.trim();
    }

    public String getReference() { return reference; }
    public String getNumeroSerie() { return numeroSerie; }
}
