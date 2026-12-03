package tn.tukhnanutha.commandes.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;

/**
 * Commande à distance envoyée à un Porteur, et son cycle de vie :
 * EN_ATTENTE → ENVOYEE → ACCUSEE → EXECUTEE | ECHOUEE, ou EXPIREE faute de réponse.
 * <p>
 * Les accusés MQTT peuvent arriver dans le désordre (le Porteur peut répondre avant que l'envoi soit noté) :
 * chaque transition ne fait jamais reculer le statut, et une fois terminée la commande ne change plus.
 * Les méthodes renvoient true quand le statut a changé (il faut alors diffuser le changement).
 */
@Entity
@Table(name = "commande", indexes = {
        @Index(name = "idx_commande_porteur_date", columnList = "porteur_code, cree_le"),
        @Index(name = "idx_commande_statut", columnList = "statut")
})
public class Commande {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Enumerated(EnumType.STRING)
    @Column(length = 32, nullable = false)
    private TypeCommande type;

    /** Paramètres validés, en JSON (ex. {"coeur":"ECRAN"}). */
    @Column(length = 500, nullable = false)
    private String parametres;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private StatutCommande statut;

    /** Identifiant Keycloak (preferred_username) de l'auteur. */
    @Column(length = 100, nullable = false)
    private String auteur;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    private Instant dateEnvoi;
    private Instant dateAccuse;
    private Instant dateFin;

    /** Message du Porteur, ou motif de l'échec / de l'expiration. */
    @Column(length = 500)
    private String message;

    protected Commande() {
    }

    public Commande(String porteurCode, TypeCommande type, String parametresJson, String auteur, Instant creeLe) {
        this.porteurCode = porteurCode;
        this.type = type;
        this.parametres = parametresJson;
        this.auteur = auteur;
        this.creeLe = creeLe;
        this.statut = StatutCommande.EN_ATTENTE;
    }

    /** Publication MQTT réussie. Si l'accusé est déjà arrivé, seule la date d'envoi est notée. */
    public boolean marquerEnvoyee(Instant t) {
        if (dateEnvoi == null) {
            dateEnvoi = t;
        }
        if (statut != StatutCommande.EN_ATTENTE) {
            return false;
        }
        statut = StatutCommande.ENVOYEE;
        return true;
    }

    /** Le Porteur confirme la réception. */
    public boolean accuser(Instant t, String message) {
        if (statut != StatutCommande.EN_ATTENTE && statut != StatutCommande.ENVOYEE) {
            return false;
        }
        statut = StatutCommande.ACCUSEE;
        dateAccuse = t;
        this.message = tronquer(message);
        return true;
    }

    /** Résultat final du Porteur (EXECUTEE ou ECHOUEE). Un résultat sans accusé préalable vaut accusé. */
    public boolean terminer(boolean reussie, Instant t, String message) {
        if (statut.estTerminal()) {
            return false;
        }
        if (dateAccuse == null) {
            dateAccuse = t;
        }
        statut = reussie ? StatutCommande.EXECUTEE : StatutCommande.ECHOUEE;
        dateFin = t;
        this.message = tronquer(message);
        return true;
    }

    /** Échec avant même l'envoi (broker MQTT injoignable). */
    public boolean echouerEnvoi(Instant t, String message) {
        if (statut != StatutCommande.EN_ATTENTE) {
            return false;
        }
        statut = StatutCommande.ECHOUEE;
        dateFin = t;
        this.message = tronquer(message);
        return true;
    }

    /**
     * EXPIREE si le Porteur n'a pas accusé réception dans {@code delaiAccuse} après l'envoi,
     * ou n'a pas donné de résultat dans {@code delaiExecution} après l'accusé.
     */
    public boolean expirerSiEnRetard(Instant maintenant, Duration delaiAccuse, Duration delaiExecution) {
        String motif = switch (statut) {
            case ENVOYEE -> enRetard(dateEnvoi, delaiAccuse, maintenant)
                    ? "Aucun accusé du Porteur sous " + delaiAccuse.toSeconds() + " s" : null;
            case EN_ATTENTE -> enRetard(creeLe, delaiAccuse, maintenant)
                    ? "Commande jamais envoyée sous " + delaiAccuse.toSeconds() + " s" : null;
            case ACCUSEE -> enRetard(dateAccuse, delaiExecution, maintenant)
                    ? "Aucun résultat du Porteur sous " + delaiExecution.toSeconds() + " s après l'accusé" : null;
            default -> null;
        };
        if (motif == null) {
            return false;
        }
        statut = StatutCommande.EXPIREE;
        dateFin = maintenant;
        message = motif;
        return true;
    }

    private static boolean enRetard(Instant depuis, Duration delai, Instant maintenant) {
        return depuis != null && !maintenant.isBefore(depuis.plus(delai));
    }

    private static String tronquer(String texte) {
        return texte == null || texte.length() <= 500 ? texte : texte.substring(0, 500);
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public TypeCommande getType() { return type; }
    public String getParametres() { return parametres; }
    public StatutCommande getStatut() { return statut; }
    public String getAuteur() { return auteur; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getDateEnvoi() { return dateEnvoi; }
    public Instant getDateAccuse() { return dateAccuse; }
    public Instant getDateFin() { return dateFin; }
    public String getMessage() { return message; }
}
