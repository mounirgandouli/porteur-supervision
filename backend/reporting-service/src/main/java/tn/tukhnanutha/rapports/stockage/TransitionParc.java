package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/** Statut parc d'un Porteur à partir d'un instant (topic « parc »). */
@Entity
@Table(name = "transition_parc",
        uniqueConstraints = @UniqueConstraint(columnNames = {"porteur_code", "horodatage", "statut_parc"}))
public class TransitionParc {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(nullable = false)
    private Instant horodatage;

    @Column(name = "statut_parc", length = 16, nullable = false)
    private String statutParc;

    protected TransitionParc() {
    }

    public TransitionParc(String porteurCode, Instant horodatage, String statutParc) {
        this.porteurCode = porteurCode;
        this.horodatage = horodatage;
        this.statutParc = statutParc;
    }

    public String getPorteurCode() { return porteurCode; }
    public Instant getHorodatage() { return horodatage; }
    public String getStatutParc() { return statutParc; }
}
