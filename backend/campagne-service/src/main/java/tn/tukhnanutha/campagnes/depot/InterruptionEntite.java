package tn.tukhnanutha.campagnes.depot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import tn.tukhnanutha.campagnes.domaine.CauseInterruption;

import java.time.Instant;

/** Interruption de diffusion enregistrée avec sa cause et sa durée (simulée et réelle). */
@Entity
@Table(name = "interruption_diffusion")
public class InterruptionEntite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "campagne_id")
    private Long campagneId;
    @Column(name = "porteur_code")
    private String porteurCode;
    @Enumerated(EnumType.STRING)
    private CauseInterruption cause;
    private Instant debut;
    private Instant fin;
    @Column(name = "duree_reelle_s")
    private Long dureeReelleS;
    @Column(name = "duree_sim_s")
    private Double dureeSimS;

    protected InterruptionEntite() {
    }

    public InterruptionEntite(Long campagneId, String porteurCode, CauseInterruption cause, Instant debut) {
        this.campagneId = campagneId;
        this.porteurCode = porteurCode;
        this.cause = cause;
        this.debut = debut;
    }

    public void clore(Instant fin, double dureeSimS) {
        this.fin = fin;
        this.dureeReelleS = Math.max(0, fin.getEpochSecond() - debut.getEpochSecond());
        this.dureeSimS = dureeSimS;
    }

    public Long getId() { return id; }
    public Long getCampagneId() { return campagneId; }
    public String getPorteurCode() { return porteurCode; }
    public CauseInterruption getCause() { return cause; }
    public Instant getDebut() { return debut; }
    public Instant getFin() { return fin; }
    public Long getDureeReelleS() { return dureeReelleS; }
    public Double getDureeSimS() { return dureeSimS; }
}
