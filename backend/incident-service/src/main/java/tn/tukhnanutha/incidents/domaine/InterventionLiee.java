package tn.tukhnanutha.incidents.domaine;

import jakarta.persistence.*;

/** Intervention liée à un incident (suivie par les événements du topic « interventions »). */
@Entity
@Table(name = "incident_intervention", uniqueConstraints = @UniqueConstraint(name = "uk_incident_intervention", columnNames = "intervention_id"))
public class InterventionLiee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long interventionId;
    @Column(length = 100)
    private String technicien;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatutIntervention statut;

    protected InterventionLiee() {
    }

    public InterventionLiee(Long interventionId, String technicien, StatutIntervention statut) {
        this.interventionId = interventionId;
        this.technicien = technicien;
        this.statut = statut;
    }

    /** Une intervention terminée ou annulée ne change plus. Renvoie true si quelque chose a changé. */
    boolean mettreAJour(String technicien, StatutIntervention nouveau) {
        if (!statut.estOuverte()) {
            return false;
        }
        boolean change = nouveau != statut || (technicien != null && !technicien.equals(this.technicien));
        if (technicien != null) {
            this.technicien = technicien;
        }
        this.statut = nouveau;
        return change;
    }

    public Long getInterventionId() { return interventionId; }
    public String getTechnicien() { return technicien; }
    public StatutIntervention getStatut() { return statut; }
}
