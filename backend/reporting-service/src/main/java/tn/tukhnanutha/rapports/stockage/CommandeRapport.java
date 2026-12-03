package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;

/** Dernier état connu d'une commande à distance (topic « commandes »). */
@Entity
@Table(name = "commande_rapport", indexes = @Index(name = "idx_commande_rapport_creation", columnList = "cree_le"))
public class CommandeRapport {

    private static final List<String> ORDRE = List.of("EN_ATTENTE", "ENVOYEE", "ACCUSEE");

    @Id
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(length = 32)
    private String type;

    @Column(length = 16)
    private String statut;

    @Column(name = "cree_le")
    private Instant creeLe;
    private Instant dateFin;

    protected CommandeRapport() {
    }

    public CommandeRapport(Long id, String porteurCode) {
        this.id = id;
        this.porteurCode = porteurCode;
    }

    public void appliquer(String type, String statut, Instant creeLe, Instant dateFin) {
        this.type = type;
        this.creeLe = creeLe != null ? creeLe : this.creeLe;
        if (rang(statut) >= rang(this.statut)) {
            this.statut = statut;
            this.dateFin = dateFin != null ? dateFin : this.dateFin;
        }
    }

    /** EN_ATTENTE < ENVOYEE < ACCUSEE < statut final. */
    private static int rang(String statut) {
        if (statut == null) {
            return -1;
        }
        int i = ORDRE.indexOf(statut);
        return i >= 0 ? i : ORDRE.size();
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public String getType() { return type; }
    public String getStatut() { return statut; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getDateFin() { return dateFin; }
}
