package tn.tukhnanutha.campagnes.depot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Set;

/** Trace d'une commande de changement de contenu (audit) ; jamais exposée telle quelle. */
@Entity
@Table(name = "commande_diffusion")
public class CommandeDiffusionEntite {

    public static final Set<String> OUVERTS = Set.of("EN_ATTENTE", "ENVOYEE", "ACCUSEE");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "campagne_id")
    private Long campagneId;
    @Column(name = "porteur_code")
    private String porteurCode;
    @Column(name = "contenu_id")
    private String contenuId;
    @Column(name = "commande_id")
    private Long commandeId;
    private String statut;
    private String motif;
    @Column(name = "cree_le")
    private Instant creeLe;
    @Column(name = "maj_le")
    private Instant majLe;

    protected CommandeDiffusionEntite() {
    }

    public CommandeDiffusionEntite(Long campagneId, String porteurCode, String contenuId, Long commandeId,
                                   String statut, String motif, Instant maintenant) {
        this.campagneId = campagneId;
        this.porteurCode = porteurCode;
        this.contenuId = contenuId;
        this.commandeId = commandeId;
        this.statut = statut;
        this.motif = tronquer(motif);
        this.creeLe = maintenant;
        this.majLe = maintenant;
    }

    public void mettreAJour(String statut, String motif, Instant maintenant) {
        this.statut = statut;
        this.motif = tronquer(motif);
        this.majLe = maintenant;
    }

    private static String tronquer(String motif) {
        return motif == null ? null : motif.length() > 500 ? motif.substring(0, 500) : motif;
    }

    public boolean ouverte() {
        return OUVERTS.contains(statut);
    }

    public Long getId() { return id; }
    public Long getCampagneId() { return campagneId; }
    public String getPorteurCode() { return porteurCode; }
    public String getContenuId() { return contenuId; }
    public Long getCommandeId() { return commandeId; }
    public String getStatut() { return statut; }
    public String getMotif() { return motif; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getMajLe() { return majLe; }
}
