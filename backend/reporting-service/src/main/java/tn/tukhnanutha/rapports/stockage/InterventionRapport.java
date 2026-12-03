package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;

/** Dernier état connu d'une intervention (topic « interventions »). */
@Entity
@Table(name = "intervention_rapport",
        indexes = @Index(name = "idx_intervention_rapport_creation", columnList = "cree_le"))
public class InterventionRapport {

    private static final List<String> ORDRE = List.of("PLANIFIEE", "EN_COURS");

    @Id
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(length = 32)
    private String alerteMetrique;

    @Column(length = 100)
    private String technicien;

    @Column(length = 200)
    private String technicienNom;

    @Column(length = 16)
    private String statut;

    @Column(name = "cree_le")
    private Instant creeLe;
    private Instant dateFin;

    protected InterventionRapport() {
    }

    public InterventionRapport(Long id, String porteurCode) {
        this.id = id;
        this.porteurCode = porteurCode;
    }

    public void appliquer(String alerteMetrique, String technicien, String technicienNom, String statut,
                          Instant creeLe, Instant dateFin) {
        this.alerteMetrique = alerteMetrique;
        this.creeLe = creeLe != null ? creeLe : this.creeLe;
        if (rang(statut) >= rang(this.statut)) {
            this.statut = statut;
            this.technicien = technicien;
            this.technicienNom = technicienNom;
            this.dateFin = dateFin != null ? dateFin : this.dateFin;
        }
    }

    /** PLANIFIEE < EN_COURS < TERMINEE / ANNULEE. */
    private static int rang(String statut) {
        if (statut == null) {
            return -1;
        }
        int i = ORDRE.indexOf(statut);
        return i >= 0 ? i : ORDRE.size();
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public String getAlerteMetrique() { return alerteMetrique; }
    public String getTechnicien() { return technicien; }
    public String getTechnicienNom() { return technicienNom; }
    public String getStatut() { return statut; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getDateFin() { return dateFin; }
}
