package tn.tukhnanutha.parc.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/** Trace d'un déplacement : on garde l'ancienne et la nouvelle position, avec le motif. */
@Entity
@Table(name = "deplacement", indexes = @Index(name = "idx_deplacement_porteur", columnList = "porteur_code, effectue_at"))
public class Deplacement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    private String ancienneVille;
    private double ancienneLatitude;
    private double ancienneLongitude;
    private String nouvelleVille;
    private double nouvelleLatitude;
    private double nouvelleLongitude;

    @Column(length = 500, nullable = false)
    private String motif;

    @Column(name = "effectue_at", nullable = false)
    private Instant effectueAt;

    protected Deplacement() {
        // pour JPA
    }

    Deplacement(String porteurCode, String ancienneVille, double ancienneLatitude, double ancienneLongitude,
                String nouvelleVille, double nouvelleLatitude, double nouvelleLongitude,
                String motif, Instant effectueAt) {
        this.porteurCode = porteurCode;
        this.ancienneVille = ancienneVille;
        this.ancienneLatitude = ancienneLatitude;
        this.ancienneLongitude = ancienneLongitude;
        this.nouvelleVille = nouvelleVille;
        this.nouvelleLatitude = nouvelleLatitude;
        this.nouvelleLongitude = nouvelleLongitude;
        this.motif = motif;
        this.effectueAt = effectueAt;
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public String getAncienneVille() { return ancienneVille; }
    public double getAncienneLatitude() { return ancienneLatitude; }
    public double getAncienneLongitude() { return ancienneLongitude; }
    public String getNouvelleVille() { return nouvelleVille; }
    public double getNouvelleLatitude() { return nouvelleLatitude; }
    public double getNouvelleLongitude() { return nouvelleLongitude; }
    public String getMotif() { return motif; }
    public Instant getEffectueAt() { return effectueAt; }
}
