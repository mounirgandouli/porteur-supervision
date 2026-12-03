package tn.tukhnanutha.rapports.stockage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;

/** Dernier état connu d'une alerte (topic « alertes »), identifiée par son id dans le service Alertes. */
@Entity
@Table(name = "alerte_rapport", indexes = @Index(name = "idx_alerte_rapport_ouverture", columnList = "ouverte_at"))
public class AlerteRapport {

    private static final List<String> ORDRE = List.of("OUVERTE", "ACQUITTEE", "RESOLUE", "CLOTUREE");

    @Id
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(length = 32)
    private String metrique;

    @Column(length = 16)
    private String severite;

    @Column(length = 16)
    private String statut;

    @Column(name = "ouverte_at")
    private Instant ouverteAt;
    private Instant acquitteeAt;
    private Instant resolueAt;
    /** REGLE ou PREDICTION (alerte préventive de l'IA, BF8) ; null pour les messages d'avant BF8. */
    @Column(length = 16)
    private String type;

    protected AlerteRapport() {
    }

    public AlerteRapport(Long id, String porteurCode) {
        this.id = id;
        this.porteurCode = porteurCode;
    }

    /** Les messages peuvent arriver dans le désordre : le statut ne recule jamais et une date connue reste. */
    public void appliquer(String metrique, String severite, String statut, Instant ouverteAt, Instant acquitteeAt,
                          Instant resolueAt, String type) {
        this.metrique = metrique;
        this.type = type != null ? type : this.type;
        this.severite = severite != null ? severite : this.severite;
        if (this.statut == null || ORDRE.indexOf(statut) >= ORDRE.indexOf(this.statut)) {
            this.statut = statut;
        }
        this.ouverteAt = ouverteAt != null ? ouverteAt : this.ouverteAt;
        this.acquitteeAt = acquitteeAt != null ? acquitteeAt : this.acquitteeAt;
        this.resolueAt = resolueAt != null ? resolueAt : this.resolueAt;
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public String getMetrique() { return metrique; }
    public String getSeverite() { return severite; }
    public String getStatut() { return statut; }
    public Instant getOuverteAt() { return ouverteAt; }
    public Instant getAcquitteeAt() { return acquitteeAt; }
    public Instant getResolueAt() { return resolueAt; }
    public String getType() { return type; }
}
