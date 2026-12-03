package tn.tukhnanutha.incidents.domaine;

import jakarta.persistence.*;

import java.time.Instant;

/** Alerte rattachée à un incident : sous-ensemble de l'alerte publiée par le service Alertes. */
@Entity
@Table(name = "incident_alerte", uniqueConstraints = @UniqueConstraint(name = "uk_incident_alerte", columnNames = "alerte_id"))
public class AlerteIncident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long alerteId;
    @Column(length = 120)
    private String regleNom;
    @Column(length = 32)
    private String metrique;
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Severite severite;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TypeAlerte type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatutAlerte statut;
    @Column(length = 500)
    private String message;
    @Column(nullable = false)
    private Instant ouverteLe;
    private Instant resolueLe;
    /** Alerte préventive remplacée par l'alerte réelle de ce numéro : elle ne compte plus. */
    private Long remplaceeParAlerteId;

    protected AlerteIncident() {
    }

    public AlerteIncident(Long alerteId, String regleNom, String metrique, Severite severite, TypeAlerte type,
                          StatutAlerte statut, String message, Instant ouverteLe, Instant resolueLe) {
        this.alerteId = alerteId;
        this.regleNom = regleNom;
        this.metrique = metrique;
        this.severite = severite;
        this.type = type;
        this.statut = statut;
        this.message = message;
        this.ouverteLe = ouverteLe;
        this.resolueLe = resolueLe;
    }

    public boolean estActive() {
        return statut.estActive();
    }

    public boolean estPreventive() {
        return type == TypeAlerte.PREDICTION;
    }

    public boolean estRemplacee() {
        return remplaceeParAlerteId != null;
    }

    /** Applique un nouvel état de l'alerte ; un statut ne revient jamais en arrière (rejeu, ordre inversé). */
    boolean mettreAJour(StatutAlerte nouveau, Instant resolueLe) {
        if (nouveau.ordinal() <= statut.ordinal()) {
            return false;
        }
        this.statut = nouveau;
        if (resolueLe != null && this.resolueLe == null) {
            this.resolueLe = resolueLe;
        }
        return true;
    }

    void remplacerPar(Long alerteId) {
        this.remplaceeParAlerteId = alerteId;
    }

    public Long getAlerteId() { return alerteId; }
    public String getRegleNom() { return regleNom; }
    public String getMetrique() { return metrique; }
    public Severite getSeverite() { return severite; }
    public TypeAlerte getType() { return type; }
    public StatutAlerte getStatut() { return statut; }
    public String getMessage() { return message; }
    public Instant getOuverteLe() { return ouverteLe; }
    public Instant getResolueLe() { return resolueLe; }
    public Long getRemplaceeParAlerteId() { return remplaceeParAlerteId; }
}
