package tn.tukhnanutha.alertes.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Règle configurable : « métrique opérateur seuil » déclenche une alerte de la sévérité donnée. */
@Entity
@Table(name = "regle_alerte")
public class RegleAlerte {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100, nullable = false)
    private String nom;

    @Enumerated(EnumType.STRING)
    @Column(length = 32, nullable = false)
    private Metrique metrique;

    @Enumerated(EnumType.STRING)
    @Column(length = 32, nullable = false)
    private Operateur operateur;

    private double seuil;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private Severite severite;

    private boolean active;

    protected RegleAlerte() {
        // pour JPA
    }

    public RegleAlerte(String nom, Metrique metrique, Operateur operateur, double seuil, Severite severite,
                       boolean active) {
        modifier(nom, metrique, operateur, seuil, severite, active);
    }

    public final void modifier(String nom, Metrique metrique, Operateur operateur, double seuil, Severite severite,
                               boolean active) {
        this.nom = nom;
        this.metrique = metrique;
        this.operateur = operateur;
        this.seuil = seuil;
        this.severite = severite;
        this.active = active;
    }

    /** « < 20 % », ou rien pour une métrique booléenne (le nom de la règle suffit). */
    public String condition() {
        return metrique.estBooleenne() ? "" : operateur.symbole() + " " + metrique.formater(seuil);
    }

    public Long getId() { return id; }
    public String getNom() { return nom; }
    public Metrique getMetrique() { return metrique; }
    public Operateur getOperateur() { return operateur; }
    public double getSeuil() { return seuil; }
    public Severite getSeverite() { return severite; }
    public boolean isActive() { return active; }
}
