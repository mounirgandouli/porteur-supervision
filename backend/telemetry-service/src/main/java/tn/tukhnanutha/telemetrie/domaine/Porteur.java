package tn.tukhnanutha.telemetrie.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.Collection;

/**
 * État courant d'un Porteur. Les dernières valeurs sont recopiées ici pour que
 * le tableau de bord n'ait pas à relire l'historique des mesures.
 */
@Entity
@Table(name = "porteur")
public class Porteur {

    private static final String SEPARATEUR_RAISONS = " | ";

    @Id
    @Column(length = 32)
    private String code;

    /** Version optimiste : deux écritures concurrentes (mesure MQTT, événement Kafka) ne s'écrasent plus. */
    @jakarta.persistence.Version
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private Long version;   // wrapper : null = nouveau Porteur (sinon save() tenterait une fusion)

    @Enumerated(EnumType.STRING)
    @Column(length = 4, nullable = false)
    private TypePorteur type;

    private String ville;
    private double latitude;
    private double longitude;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private StatutPorteur statut;

    /** Statut administratif recopié du service Parc ; null = Porteur non enregistré. */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private StatutParc statutParc;

    @Column(length = 500)
    private String raisons;

    private Instant premiereMesureAt;
    private Instant derniereMesureAt;

    /** Heure simulée (HH:mm) du dernier message, null pour un Porteur réel. */
    @Column(length = 5)
    private String heureSimulee;

    /** Mode économie (commande à distance) ; null tant qu'aucune mesure ne l'a indiqué. */
    private Boolean modeEconomie;
    @Column(length = 64)
    private String contenuEcran;
    @Column(length = 500)
    private String pannesSimulees;

    private double batteriePct;
    private double productionW;
    private double consommationW;
    private int utilisateursWifi;
    private double debitMbps;
    private boolean ecranActif;
    private double temperatureC;

    protected Porteur() {
        // pour JPA
    }

    public Porteur(String code, TypePorteur type) {
        this.code = code;
        this.type = type;
        this.statut = StatutPorteur.EN_SERVICE;
    }

    /**
     * Recopie la fiche publiée par le service Parc, qui fait foi pour l'identité et la position
     * (la position contenue dans la télémétrie peut avoir un temps de retard après un déplacement).
     */
    public void appliquerFiche(TypePorteur type, String ville, double latitude, double longitude, StatutParc statutParc) {
        this.type = type;
        this.ville = ville;
        this.latitude = latitude;
        this.longitude = longitude;
        this.statutParc = statutParc;
    }

    /** Premier message d'un Porteur planifié. */
    public void marquerEnService() {
        if (statutParc == StatutParc.PLANIFIE) {
            statutParc = StatutParc.EN_SERVICE;
        }
    }

    /** Un Porteur inconnu du parc ou retiré ne doit plus produire de mesures. */
    public boolean accepteLaTelemetrie() {
        return statutParc != null && statutParc != StatutParc.RETIRE;
    }

    public void appliquerMesure(Mesure m, String heureSimulee, EvaluateurStatut.Evaluation evaluation, Instant recueA) {
        this.heureSimulee = heureSimulee;
        this.batteriePct = m.getBatteriePct();
        this.productionW = m.getProductionSolaireW() + m.getProductionEolienneW();
        this.consommationW = m.getConsommationW();
        this.utilisateursWifi = m.getUtilisateursWifi();
        this.debitMbps = m.getDebitMbps();
        this.ecranActif = m.isEcranActif();
        this.temperatureC = m.getTemperatureC();
        this.statut = evaluation.statut();
        this.raisons = String.join(SEPARATEUR_RAISONS, evaluation.raisons());
        if (this.premiereMesureAt == null) {
            this.premiereMesureAt = recueA;
        }
        this.derniereMesureAt = recueA;
    }

    /** Nouveau statut calculé à partir des alertes actives, entre deux mesures. */
    public void appliquerEvaluation(EvaluateurStatut.Evaluation evaluation) {
        this.statut = evaluation.statut();
        this.raisons = String.join(SEPARATEUR_RAISONS, evaluation.raisons());
    }

    public void passerHorsLigne(String raison) {
        this.statut = StatutPorteur.HORS_LIGNE;
        this.raisons = raison;
    }

    public List<String> listeRaisons() {
        if (raisons == null || raisons.isBlank()) {
            return List.of();
        }
        return Arrays.asList(raisons.split(" \\| "));
    }

    public String getCode() { return code; }
    public TypePorteur getType() { return type; }
    public String getVille() { return ville; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public StatutPorteur getStatut() { return statut; }
    public StatutParc getStatutParc() { return statutParc; }
    public Instant getPremiereMesureAt() { return premiereMesureAt; }
    public Instant getDerniereMesureAt() { return derniereMesureAt; }
    public String getHeureSimulee() { return heureSimulee; }
    public boolean isModeEconomie() { return Boolean.TRUE.equals(modeEconomie); }
    public String getContenuEcran() { return contenuEcran; }
    public List<String> getPannesSimulees() {
        return pannesSimulees == null || pannesSimulees.isBlank() ? List.of() : List.of(pannesSimulees.split(","));
    }

    /** L'état vient du topic « pannes » publié par le simulateur ; il reste visible même hors ligne. */
    public void appliquerEtatPanneSimulee(String panne, boolean active) {
        Set<String> etat = new TreeSet<>(getPannesSimulees());
        if (active) etat.add(panne); else etat.remove(panne);
        pannesSimulees = etat.isEmpty() ? null : String.join(",", etat);
    }

    /** Recopie l'état complet que le simulateur joint à sa mesure la plus récente. */
    public void noterPannesSimulees(Collection<String> pannes) {
        Set<String> etat = new TreeSet<>(pannes);
        pannesSimulees = etat.isEmpty() ? null : String.join(",", etat);
    }

    /** État des réglages pilotés par les commandes à distance, tel que rapporté par la dernière mesure. */
    public void noterReglages(boolean modeEconomie, String contenuEcran) {
        this.modeEconomie = modeEconomie;
        this.contenuEcran = contenuEcran;
    }
    public double getBatteriePct() { return batteriePct; }
    public double getProductionW() { return productionW; }
    public double getConsommationW() { return consommationW; }
    public int getUtilisateursWifi() { return utilisateursWifi; }
    public double getDebitMbps() { return debitMbps; }
    public boolean isEcranActif() { return ecranActif; }
    public double getTemperatureC() { return temperatureC; }
}
