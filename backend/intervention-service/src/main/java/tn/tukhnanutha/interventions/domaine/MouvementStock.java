package tn.tukhnanutha.interventions.domaine;

import jakarta.persistence.*;

import java.time.Instant;

/** Journal immuable des mouvements de stock : quantité négative pour une sortie, positive pour une entrée. */
@Entity
@Table(name = "mouvement_stock", indexes = @Index(name = "idx_mouvement_stock_date", columnList = "date_mouvement"))
public class MouvementStock {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "date_mouvement", nullable = false)
    private Instant date;
    @Column(name = "piece_reference", length = 40, nullable = false)
    private String pieceReference;
    @Column(nullable = false)
    private int quantite;
    @Enumerated(EnumType.STRING) @Column(length = 24, nullable = false)
    private TypeMouvement type;
    @Column(name = "intervention_id")
    private Long interventionId;
    @Column(length = 100, nullable = false)
    private String auteur;

    protected MouvementStock() {}

    public MouvementStock(Instant date, String pieceReference, int quantite, TypeMouvement type, Long interventionId,
                          String auteur) {
        this.date = date;
        this.pieceReference = pieceReference;
        this.quantite = quantite;
        this.type = type;
        this.interventionId = interventionId;
        this.auteur = auteur;
    }

    public Long getId() { return id; }
    public Instant getDate() { return date; }
    public String getPieceReference() { return pieceReference; }
    public int getQuantite() { return quantite; }
    public TypeMouvement getType() { return type; }
    public Long getInterventionId() { return interventionId; }
    public String getAuteur() { return auteur; }
}
