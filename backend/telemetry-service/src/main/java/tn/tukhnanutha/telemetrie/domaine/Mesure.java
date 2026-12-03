package tn.tukhnanutha.telemetrie.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Une mesure reçue d'un Porteur. En version 1 elle est stockée dans PostgreSQL ;
 * au sprint « Télémétrie temps réel » cette table passera en hypertable TimescaleDB.
 */
@Entity
@Table(name = "mesure", indexes = @Index(name = "idx_mesure_porteur_date", columnList = "porteur_code, horodatage"))
public class Mesure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(nullable = false)
    private Instant horodatage;

    private double batteriePct;
    private double productionSolaireW;
    private double productionEolienneW;
    private double consommationW;
    private int utilisateursWifi;
    private double debitMbps;
    private boolean ecranActif;
    private double temperatureC;
    private double humiditePct;
    private double ventKmh;

    protected Mesure() {
        // pour JPA
    }

    public Mesure(String porteurCode, Instant horodatage, double batteriePct, double productionSolaireW,
                  double productionEolienneW, double consommationW, int utilisateursWifi, double debitMbps,
                  boolean ecranActif, double temperatureC, double humiditePct, double ventKmh) {
        this.porteurCode = porteurCode;
        this.horodatage = horodatage;
        this.batteriePct = batteriePct;
        this.productionSolaireW = productionSolaireW;
        this.productionEolienneW = productionEolienneW;
        this.consommationW = consommationW;
        this.utilisateursWifi = utilisateursWifi;
        this.debitMbps = debitMbps;
        this.ecranActif = ecranActif;
        this.temperatureC = temperatureC;
        this.humiditePct = humiditePct;
        this.ventKmh = ventKmh;
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public Instant getHorodatage() { return horodatage; }
    public double getBatteriePct() { return batteriePct; }
    public double getProductionSolaireW() { return productionSolaireW; }
    public double getProductionEolienneW() { return productionEolienneW; }
    public double getConsommationW() { return consommationW; }
    public int getUtilisateursWifi() { return utilisateursWifi; }
    public double getDebitMbps() { return debitMbps; }
    public boolean isEcranActif() { return ecranActif; }
    public double getTemperatureC() { return temperatureC; }
    public double getHumiditePct() { return humiditePct; }
    public double getVentKmh() { return ventKmh; }
}
