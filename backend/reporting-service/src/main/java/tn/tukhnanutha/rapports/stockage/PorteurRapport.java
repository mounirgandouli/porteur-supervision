package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Registre des Porteurs vus par les rapports (topics « parc », « mesures », « statuts ») : ville, type et position
 * pour les filtres et les cartes, et leur état courant pour les espaces filiales (dernière mesure, statut, et depuis
 * quand un écran est éteint, un Porteur hors ligne ou en batterie faible).
 */
@Entity
@Table(name = "porteur_rapport")
public class PorteurRapport {

    @Id
    @Column(length = 32)
    private String code;

    @Column(length = 100)
    private String ville;

    @Column(length = 4)
    private String type;

    private Double latitude;
    private Double longitude;

    @Column(length = 16)
    private String statutParc;

    @Column(length = 16)
    private String statutTechnique;

    private Instant derniereMesure;
    private Double batteriePct;
    private Double debitMbps;
    private Integer utilisateurs;
    private Boolean ecranActif;
    private Boolean modeEconomie;
    @Column(length = 64)
    private String contenuEcran;
    private Double temperatureC;
    private Double humiditePct;
    private Double ventKmh;
    private Double productionW;
    private Double consommationW;

    private Instant ecranEteintDepuis;
    private Instant horsLigneDepuis;
    private Instant batterieFaibleDepuis;

    protected PorteurRapport() {
    }

    public PorteurRapport(String code) {
        this.code = code;
    }

    /** Les valeurs inconnues (null) ne remplacent pas les valeurs connues. */
    public void renseigner(String ville, String type) {
        if (ville != null && !ville.isBlank()) {
            this.ville = ville;
        }
        if (type != null && !type.isBlank()) {
            this.type = type;
        }
    }

    public void placer(Double latitude, Double longitude) {
        if (latitude != null && longitude != null && (latitude != 0 || longitude != 0)) {
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    public void changerStatutParc(String statut) {
        if (statut != null) {
            this.statutParc = statut;
        }
    }

    /** Changement de statut technique (topic « statuts »), dans l'ordre des instants. */
    public void changerStatutTechnique(String statut, Instant depuis) {
        this.statutTechnique = statut;
        if ("HORS_LIGNE".equals(statut)) {
            if (horsLigneDepuis == null) {
                horsLigneDepuis = depuis;
            }
        } else {
            horsLigneDepuis = null;
        }
    }

    /**
     * Dernière mesure ; une mesure plus ancienne que la dernière connue (relecture) ne change pas l'état courant.
     */
    public void appliquerMesure(Instant t, double batterie, double debit, int utilisateurs, boolean ecranActif,
                                Boolean modeEconomie, String contenuEcran, double temperature, double humidite,
                                double vent, double productionW, double consommationW, double seuilBatterieFaible) {
        if (derniereMesure != null && t.isBefore(derniereMesure)) {
            return;
        }
        derniereMesure = t;
        batteriePct = batterie;
        debitMbps = debit;
        this.utilisateurs = utilisateurs;
        this.ecranActif = ecranActif;
        if (modeEconomie != null) {
            this.modeEconomie = modeEconomie;
        }
        if (contenuEcran != null) {
            this.contenuEcran = contenuEcran;
        }
        temperatureC = temperature;
        humiditePct = humidite;
        ventKmh = vent;
        this.productionW = productionW;
        this.consommationW = consommationW;
        boolean avecEcran = !"D".equals(type);
        ecranEteintDepuis = avecEcran && !ecranActif ? (ecranEteintDepuis == null ? t : ecranEteintDepuis) : null;
        batterieFaibleDepuis = batterie < seuilBatterieFaible ? (batterieFaibleDepuis == null ? t : batterieFaibleDepuis) : null;
        // une mesure reçue prouve que le Porteur est joignable
        if ("HORS_LIGNE".equals(statutTechnique)) {
            statutTechnique = null;
            horsLigneDepuis = null;
        }
    }

    public String getCode() { return code; }
    public String getVille() { return ville; }
    public String getType() { return type; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public String getStatutParc() { return statutParc; }
    public String getStatutTechnique() { return statutTechnique; }
    public Instant getDerniereMesure() { return derniereMesure; }
    public Double getBatteriePct() { return batteriePct; }
    public Double getDebitMbps() { return debitMbps; }
    public Integer getUtilisateurs() { return utilisateurs; }
    public Boolean getEcranActif() { return ecranActif; }
    public Boolean getModeEconomie() { return modeEconomie; }
    public String getContenuEcran() { return contenuEcran; }
    public Double getTemperatureC() { return temperatureC; }
    public Double getHumiditePct() { return humiditePct; }
    public Double getVentKmh() { return ventKmh; }
    public Double getProductionW() { return productionW; }
    public Double getConsommationW() { return consommationW; }
    public Instant getEcranEteintDepuis() { return ecranEteintDepuis; }
    public Instant getHorsLigneDepuis() { return horsLigneDepuis; }
    public Instant getBatterieFaibleDepuis() { return batterieFaibleDepuis; }
}
