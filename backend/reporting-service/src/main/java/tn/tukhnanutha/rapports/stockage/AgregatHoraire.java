package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * Télémétrie d'un Porteur sur une heure (réelle) : on garde des sommes, jamais chaque mesure.
 * Énergies en Wh (puissance × durée depuis la mesure précédente).
 */
@Entity
@Table(name = "agregat_horaire", uniqueConstraints = @UniqueConstraint(columnNames = {"porteur_code", "heure"}))
public class AgregatHoraire {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    /** Début de l'heure (UTC, tronqué à l'heure). */
    @Column(nullable = false)
    private Instant heure;

    private long nbMesures;
    private double solaireWh;
    private double eolienWh;
    private double consommationWh;
    private long sommeUtilisateurs;
    private long mesuresAvecEcran;
    private long mesuresEcranActif;
    /** Temps passé écran éteint (Porteurs à écran), en secondes. */
    private double ecranEteintSecondes;
    private long mesuresModeEconomie;
    private double sommeDebit;
    private double sommeBatterie;
    private long mesuresBatterieFaible;
    private double sommeTemperature;
    private Double minTemperature;
    private Double maxTemperature;
    private double sommeHumidite;
    private double sommeVent;
    private double maxVent;
    /** Plus grand nombre d'utilisateurs Wi-Fi relevé dans l'heure. */
    private int maxUtilisateurs;

    protected AgregatHoraire() {
    }

    public AgregatHoraire(String porteurCode, Instant heure) {
        this.porteurCode = porteurCode;
        this.heure = heure;
    }

    /** Une mesure, telle qu'elle s'additionne dans l'agrégat. */
    public record Releve(double solaireW, double eolienW, double consommationW, int utilisateurs, boolean avecEcran,
                         boolean ecranActif, boolean modeEconomie, double debitMbps, double batteriePct,
                         boolean batterieFaible, double temperatureC, double humiditePct, double ventKmh) {
    }

    public void ajouter(AgregatHoraire a) {
        nbMesures += a.nbMesures;
        solaireWh += a.solaireWh;
        eolienWh += a.eolienWh;
        consommationWh += a.consommationWh;
        sommeUtilisateurs += a.sommeUtilisateurs;
        mesuresAvecEcran += a.mesuresAvecEcran;
        mesuresEcranActif += a.mesuresEcranActif;
        ecranEteintSecondes += a.ecranEteintSecondes;
        mesuresModeEconomie += a.mesuresModeEconomie;
        sommeDebit += a.sommeDebit;
        sommeBatterie += a.sommeBatterie;
        mesuresBatterieFaible += a.mesuresBatterieFaible;
        sommeTemperature += a.sommeTemperature;
        minTemperature = a.minTemperature == null ? minTemperature
                : minTemperature == null ? a.minTemperature : Math.min(minTemperature, a.minTemperature);
        maxTemperature = a.maxTemperature == null ? maxTemperature
                : maxTemperature == null ? a.maxTemperature : Math.max(maxTemperature, a.maxTemperature);
        sommeHumidite += a.sommeHumidite;
        sommeVent += a.sommeVent;
        maxVent = Math.max(maxVent, a.maxVent);
        maxUtilisateurs = Math.max(maxUtilisateurs, a.maxUtilisateurs);
    }

    /**
     * @param heures durée représentée par la mesure, en heures
     */
    public void ajouterMesure(double heures, Releve r) {
        nbMesures++;
        solaireWh += r.solaireW() * heures;
        eolienWh += r.eolienW() * heures;
        consommationWh += r.consommationW() * heures;
        sommeUtilisateurs += r.utilisateurs();
        maxUtilisateurs = Math.max(maxUtilisateurs, r.utilisateurs());
        if (r.avecEcran()) {
            mesuresAvecEcran++;
            if (r.ecranActif()) {
                mesuresEcranActif++;
            } else {
                ecranEteintSecondes += heures * 3600;
            }
        }
        if (r.modeEconomie()) {
            mesuresModeEconomie++;
        }
        sommeDebit += r.debitMbps();
        sommeBatterie += r.batteriePct();
        if (r.batterieFaible()) {
            mesuresBatterieFaible++;
        }
        sommeTemperature += r.temperatureC();
        minTemperature = minTemperature == null ? r.temperatureC() : Math.min(minTemperature, r.temperatureC());
        maxTemperature = maxTemperature == null ? r.temperatureC() : Math.max(maxTemperature, r.temperatureC());
        sommeHumidite += r.humiditePct();
        sommeVent += r.ventKmh();
        maxVent = Math.max(maxVent, r.ventKmh());
    }

    public String getPorteurCode() { return porteurCode; }
    public Instant getHeure() { return heure; }
    public long getNbMesures() { return nbMesures; }
    public double getSolaireWh() { return solaireWh; }
    public double getEolienWh() { return eolienWh; }
    public double getConsommationWh() { return consommationWh; }
    public long getSommeUtilisateurs() { return sommeUtilisateurs; }
    public long getMesuresAvecEcran() { return mesuresAvecEcran; }
    public long getMesuresEcranActif() { return mesuresEcranActif; }
    public double getEcranEteintSecondes() { return ecranEteintSecondes; }
    public long getMesuresModeEconomie() { return mesuresModeEconomie; }
    public double getSommeDebit() { return sommeDebit; }
    public double getSommeBatterie() { return sommeBatterie; }
    public long getMesuresBatterieFaible() { return mesuresBatterieFaible; }
    public double getSommeTemperature() { return sommeTemperature; }
    public Double getMinTemperature() { return minTemperature; }
    public Double getMaxTemperature() { return maxTemperature; }
    public double getSommeHumidite() { return sommeHumidite; }
    public double getSommeVent() { return sommeVent; }
    public double getMaxVent() { return maxVent; }
    public int getMaxUtilisateurs() { return maxUtilisateurs; }
}
