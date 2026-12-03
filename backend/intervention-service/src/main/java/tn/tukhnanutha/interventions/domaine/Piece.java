package tn.tukhnanutha.interventions.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Pièce de rechange et son stock (règles sans Spring, avec le mapping JPA). Le stock ne devient jamais négatif :
 * une sortie plus grande que la quantité disponible est refusée (409).
 */
@Entity
@Table(name = "piece")
public class Piece {

    public static final int QUANTITE_MAX = 10_000;

    @Id @Column(length = 40)
    private String reference;
    @Column(length = 120, nullable = false)
    private String libelle;
    @Column(nullable = false)
    private int quantite;
    @Column(name = "seuil_minimal", nullable = false)
    private int seuilMinimal;

    protected Piece() {}

    public Piece(String reference, String libelle, int quantite, int seuilMinimal) {
        if (quantite < 0 || seuilMinimal < 0) {
            throw new IllegalArgumentException("Quantité et seuil doivent être positifs ou nuls");
        }
        this.reference = reference;
        this.libelle = libelle;
        this.quantite = quantite;
        this.seuilMinimal = seuilMinimal;
    }

    /** Retire des pièces du stock. */
    public void retirer(int nombre) {
        if (nombre < 1) {
            throw new OperationRefuseeException("La quantité de « " + libelle + " » doit être d'au moins 1");
        }
        if (nombre > quantite) {
            throw new OperationRefuseeException("Stock insuffisant pour « " + libelle + " » : " + quantite
                    + " disponible(s), " + nombre + " demandée(s)");
        }
        quantite -= nombre;
    }

    /** Ajoute des pièces au stock (réapprovisionnement). */
    public void ajouter(int nombre) {
        if (nombre < 1 || (long) quantite + nombre > QUANTITE_MAX) {
            throw new OperationRefuseeException("Réapprovisionnement de « " + libelle + " » : quantité attendue d'au moins 1, "
                    + "pour un stock total de " + QUANTITE_MAX + " au plus");
        }
        quantite += nombre;
    }

    /** Stock bas : la quantité est au seuil minimal ou en dessous. */
    public boolean stockBas() {
        return quantite <= seuilMinimal;
    }

    public String getReference() { return reference; }
    public String getLibelle() { return libelle; }
    public int getQuantite() { return quantite; }
    public int getSeuilMinimal() { return seuilMinimal; }
}
