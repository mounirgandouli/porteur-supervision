package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Dernier état connu d'un incident (topic « incidents », BF11). Un instantané plus ancien que celui déjà gardé est ignoré
 * (rejeu, ordre inversé) : la date de calcul de l'instantané (heureServeur) fait foi.
 */
@Entity
@Table(name = "incident_rapport", indexes = @Index(name = "idx_incident_rapport_creation", columnList = "cree_le"))
public class IncidentRapport {

    @Id
    private Long id;

    @Column(length = 16)
    private String numero;
    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;
    @Column(length = 20)
    private String statut;
    @Column(length = 16)
    private String priorite;
    @Column(name = "cree_le")
    private Instant creeLe;
    private Instant debutSla;
    private Instant echeanceAcquittement;
    private Instant echeanceResolution;
    private Instant acquitteLe;
    private Instant resoluLe;
    private Instant clotureLe;
    private int reouvertures;
    private boolean acquittementManque;
    private boolean resolutionManquee;
    @Column(length = 16)
    private String escaladeMax;
    /** Métriques des alertes et techniciens des interventions, séparés par des virgules. */
    @Column(length = 300)
    private String metriques;
    @Column(length = 500)
    private String techniciens;
    private Instant majLe;

    protected IncidentRapport() {
    }

    public IncidentRapport(Long id, String porteurCode) {
        this.id = id;
        this.porteurCode = porteurCode;
    }

    /** @return false si l'instantané reçu est plus ancien que celui gardé */
    public boolean appliquer(String numero, String statut, String priorite, Instant creeLe, Instant debutSla,
                             Instant echeanceAcquittement, Instant echeanceResolution, Instant acquitteLe,
                             Instant resoluLe, Instant clotureLe, int reouvertures, boolean acquittementManque,
                             boolean resolutionManquee, String escaladeMax, String metriques, String techniciens,
                             Instant instantane) {
        if (majLe != null && instantane != null && instantane.isBefore(majLe)) {
            return false;
        }
        this.numero = numero;
        this.statut = statut;
        this.priorite = priorite;
        this.creeLe = creeLe;
        this.debutSla = debutSla;
        this.echeanceAcquittement = echeanceAcquittement;
        this.echeanceResolution = echeanceResolution;
        this.acquitteLe = acquitteLe;
        this.resoluLe = resoluLe;
        this.clotureLe = clotureLe;
        this.reouvertures = reouvertures;
        this.acquittementManque = acquittementManque;
        this.resolutionManquee = resolutionManquee;
        this.escaladeMax = escaladeMax;
        this.metriques = tronquer(metriques, 300);
        this.techniciens = tronquer(techniciens, 500);
        this.majLe = instantane != null ? instantane : this.majLe;
        return true;
    }

    private static String tronquer(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    public Long getId() { return id; }
    public String getNumero() { return numero; }
    public String getPorteurCode() { return porteurCode; }
    public String getStatut() { return statut; }
    public String getPriorite() { return priorite; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getDebutSla() { return debutSla; }
    public Instant getEcheanceAcquittement() { return echeanceAcquittement; }
    public Instant getEcheanceResolution() { return echeanceResolution; }
    public Instant getAcquitteLe() { return acquitteLe; }
    public Instant getResoluLe() { return resoluLe; }
    public Instant getClotureLe() { return clotureLe; }
    public int getReouvertures() { return reouvertures; }
    public boolean isAcquittementManque() { return acquittementManque; }
    public boolean isResolutionManquee() { return resolutionManquee; }
    public String getEscaladeMax() { return escaladeMax; }
    public String getMetriques() { return metriques; }
    public String getTechniciens() { return techniciens; }
    public Instant getMajLe() { return majLe; }
}
