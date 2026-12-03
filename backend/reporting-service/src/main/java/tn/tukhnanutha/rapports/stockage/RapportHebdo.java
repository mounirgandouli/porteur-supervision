package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.time.LocalDate;

/** Rapport hebdomadaire d'une filiale (généré chaque lundi pour la semaine précédente), PDF et Excel. */
@Entity
@Table(name = "rapport_hebdo", uniqueConstraints = @UniqueConstraint(columnNames = {"filiale", "debut"}))
public class RapportHebdo {

    private static final int TAILLE_MAX = 20_000_000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 16, nullable = false)
    private String filiale;

    /** Lundi de la semaine couverte. */
    @Column(nullable = false)
    private LocalDate debut;

    /** Dimanche de la semaine couverte. */
    @Column(nullable = false)
    private LocalDate fin;

    @Column(nullable = false)
    private Instant genereLe;

    @Basic(fetch = FetchType.LAZY)
    @Column(length = TAILLE_MAX, nullable = false)
    private byte[] pdf;

    @Basic(fetch = FetchType.LAZY)
    @Column(length = TAILLE_MAX, nullable = false)
    private byte[] xlsx;

    protected RapportHebdo() {
    }

    public RapportHebdo(String filiale, LocalDate debut, LocalDate fin, Instant genereLe, byte[] pdf, byte[] xlsx) {
        this.filiale = filiale;
        this.debut = debut;
        this.fin = fin;
        this.genereLe = genereLe;
        this.pdf = pdf;
        this.xlsx = xlsx;
    }

    public Long getId() { return id; }
    public String getFiliale() { return filiale; }
    public LocalDate getDebut() { return debut; }
    public LocalDate getFin() { return fin; }
    public Instant getGenereLe() { return genereLe; }
    public byte[] getPdf() { return pdf; }
    public byte[] getXlsx() { return xlsx; }
}
