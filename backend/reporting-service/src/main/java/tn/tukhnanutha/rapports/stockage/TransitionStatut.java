package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/** Changement de statut technique d'un Porteur (topic « statuts »). */
@Entity
@Table(name = "transition_statut",
        uniqueConstraints = @UniqueConstraint(columnNames = {"porteur_code", "horodatage", "nouveau_statut"}))
public class TransitionStatut {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(nullable = false)
    private Instant horodatage;

    @Column(name = "ancien_statut", length = 16)
    private String ancienStatut;

    @Column(name = "nouveau_statut", length = 16, nullable = false)
    private String nouveauStatut;

    protected TransitionStatut() {
    }

    public TransitionStatut(String porteurCode, Instant horodatage, String ancienStatut, String nouveauStatut) {
        this.porteurCode = porteurCode;
        this.horodatage = horodatage;
        this.ancienStatut = ancienStatut;
        this.nouveauStatut = nouveauStatut;
    }

    public String getPorteurCode() { return porteurCode; }
    public Instant getHorodatage() { return horodatage; }
    public String getAncienStatut() { return ancienStatut; }
    public String getNouveauStatut() { return nouveauStatut; }
}
