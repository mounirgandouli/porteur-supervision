package tn.tukhnanutha.incidents.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Délais SLA d'une priorité, tels que stockés (modifiables par l'administrateur). */
@Entity
@Table(name = "sla_config")
public class ParametreSla {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Priorite priorite;
    @Column(nullable = false)
    private int acquittementMinutes;
    @Column(nullable = false)
    private int resolutionMinutes;

    protected ParametreSla() {
    }

    public ParametreSla(Priorite priorite, DelaisSla delais) {
        this.priorite = priorite;
        modifier(delais);
    }

    public void modifier(DelaisSla delais) {
        this.acquittementMinutes = delais.acquittementMinutes();
        this.resolutionMinutes = delais.resolutionMinutes();
    }

    public Priorite getPriorite() { return priorite; }

    public DelaisSla delais() {
        return new DelaisSla(acquittementMinutes, resolutionMinutes);
    }
}
