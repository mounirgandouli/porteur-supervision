package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Anomalie détectée par l'IA (BF8) : des prédictions anormales consécutives sur la même métrique forment une seule
 * anomalie, du début à la fin.
 */
@Entity
@Table(name = "anomalie_rapport", indexes = @Index(name = "idx_anomalie_rapport_debut", columnList = "debut"))
public class AnomalieRapport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;
    @Column(nullable = false)
    private Instant debut;
    private Instant fin;
    @Column(length = 16)
    private String metrique;
    @Column(length = 32)
    private String metriqueAlerte;
    @Column(length = 300)
    private String explication;
    private double score;

    protected AnomalieRapport() {
    }

    public AnomalieRapport(String porteurCode, Instant debut, String metrique, String metriqueAlerte,
                           String explication, double score) {
        this.porteurCode = porteurCode;
        this.debut = debut;
        this.fin = debut;
        this.metrique = metrique;
        this.metriqueAlerte = metriqueAlerte;
        this.explication = PredictionRapport.tronquer(explication, 300);
        this.score = score;
    }

    public void prolonger(Instant instant, String explication, double score) {
        if (instant != null && (fin == null || instant.isAfter(fin))) {
            this.fin = instant;
        }
        this.explication = PredictionRapport.tronquer(explication, 300);
        this.score = Math.max(this.score, score);
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public Instant getDebut() { return debut; }
    public Instant getFin() { return fin; }
    public String getMetrique() { return metrique; }
    public String getMetriqueAlerte() { return metriqueAlerte; }
    public String getExplication() { return explication; }
    public double getScore() { return score; }
}
