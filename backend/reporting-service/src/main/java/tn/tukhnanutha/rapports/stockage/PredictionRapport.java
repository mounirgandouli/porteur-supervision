package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Dernière prédiction de l'IA pour un Porteur (topic « predictions », BF8) ; une plus ancienne ne remplace rien. */
@Entity
@Table(name = "prediction_rapport")
public class PredictionRapport {

    @Id
    @Column(name = "porteur_code", length = 32)
    private String porteurCode;

    private Instant horodatage;
    private Instant calculeeLe;
    private Instant expireLe;
    private Double batteriePct;
    private Double autonomieH;
    private int risque;
    private boolean anomalie;
    private double scoreAnomalie;
    @Column(length = 16)
    private String metriqueEnCause;
    @Column(length = 32)
    private String metriqueAlerte;
    @Column(length = 500)
    private String explication;
    @Column(length = 300)
    private String anomalieExplication;

    protected PredictionRapport() {
    }

    public PredictionRapport(String porteurCode) {
        this.porteurCode = porteurCode;
    }

    /** @return false si la prédiction reçue est plus ancienne que celle gardée */
    public boolean appliquer(Instant horodatage, Double batteriePct, Double autonomieH, int risque, boolean anomalie,
                             double scoreAnomalie, String metriqueEnCause, String metriqueAlerte, String explication,
                             String anomalieExplication) {
        if (this.horodatage != null && horodatage != null && horodatage.isBefore(this.horodatage)) {
            return false;
        }
        this.horodatage = horodatage;
        this.batteriePct = batteriePct;
        this.autonomieH = autonomieH;
        this.risque = risque;
        this.anomalie = anomalie;
        this.scoreAnomalie = scoreAnomalie;
        this.metriqueEnCause = metriqueEnCause;
        this.metriqueAlerte = metriqueAlerte;
        this.explication = tronquer(explication, 500);
        this.anomalieExplication = tronquer(anomalieExplication, 300);
        return true;
    }

    static String tronquer(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    public String getPorteurCode() { return porteurCode; }
    public Instant getHorodatage() { return horodatage; }
    public Instant getCalculeeLe() { return calculeeLe; }
    public Instant getExpireLe() { return expireLe; }
    public void dater(java.time.Instant calcul, java.time.Instant expiration) {
        this.calculeeLe = calcul;
        this.expireLe = expiration;
    }
    public Double getBatteriePct() { return batteriePct; }
    public Double getAutonomieH() { return autonomieH; }
    public int getRisque() { return risque; }
    public boolean isAnomalie() { return anomalie; }
    public double getScoreAnomalie() { return scoreAnomalie; }
    public String getMetriqueEnCause() { return metriqueEnCause; }
    public String getMetriqueAlerte() { return metriqueAlerte; }
    public String getExplication() { return explication; }
    public String getAnomalieExplication() { return anomalieExplication; }
}
