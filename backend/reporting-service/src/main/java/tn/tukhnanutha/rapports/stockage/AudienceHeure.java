package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDate;

/** Utilisateurs Wi-Fi d'un Porteur, par jour (réel) et heure simulée de la journée (0-23). */
@Entity
@Table(name = "audience_heure",
        uniqueConstraints = @UniqueConstraint(columnNames = {"porteur_code", "jour", "heure_simulee"}))
public class AudienceHeure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(nullable = false)
    private LocalDate jour;

    @Column(name = "heure_simulee", nullable = false)
    private int heureSimulee;

    private long sommeUtilisateurs;
    private long nbMesures;

    protected AudienceHeure() {
    }

    public AudienceHeure(String porteurCode, LocalDate jour, int heureSimulee) {
        this.porteurCode = porteurCode;
        this.jour = jour;
        this.heureSimulee = heureSimulee;
    }

    public void ajouter(long utilisateurs, long mesures) {
        sommeUtilisateurs += utilisateurs;
        nbMesures += mesures;
    }

    public String getPorteurCode() { return porteurCode; }
    public LocalDate getJour() { return jour; }
    public int getHeureSimulee() { return heureSimulee; }
    public long getSommeUtilisateurs() { return sommeUtilisateurs; }
    public long getNbMesures() { return nbMesures; }
}
