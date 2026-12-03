package tn.tukhnanutha.telemetrie.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Copie locale d'une alerte OUVERTE ou ACQUITTEE du service Alertes (topic « alertes »).
 * L'identifiant est celui du service Alertes ; la ligne disparaît quand l'alerte est résolue ou clôturée.
 */
@Entity
@Table(name = "alerte_active", indexes = @Index(name = "idx_alerte_active_porteur", columnList = "porteur_code"))
public class AlerteActive {

    /** Métrique des alertes « Porteur hors ligne » : ce statut-là est déterminé ici, pas déduit des alertes. */
    public static final String METRIQUE_HORS_LIGNE = "HORS_LIGNE";

    @Id
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(length = 32)
    private String metrique;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private Severite severite;

    @Column(length = 300, nullable = false)
    private String message;

    private Instant ouverteAt;

    protected AlerteActive() {
        // pour JPA
    }

    public AlerteActive(Long id, String porteurCode, String metrique, Severite severite, String message,
                        Instant ouverteAt) {
        this.id = id;
        this.porteurCode = porteurCode;
        this.metrique = metrique;
        this.severite = severite;
        this.message = message;
        this.ouverteAt = ouverteAt;
    }

    public boolean estHorsLigne() {
        return METRIQUE_HORS_LIGNE.equals(metrique);
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public String getMetrique() { return metrique; }
    public Severite getSeverite() { return severite; }
    public String getMessage() { return message; }
    public Instant getOuverteAt() { return ouverteAt; }
}
