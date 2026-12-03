package tn.tukhnanutha.alertes.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Alerte levée par une règle pour un Porteur. Le nom de la règle et la sévérité sont recopiés :
 * l'historique reste lisible même si la règle est modifiée ou supprimée ensuite.
 */
@Entity
@Table(name = "alerte", indexes = {
        @Index(name = "idx_alerte_porteur_statut", columnList = "porteur_code, statut"),
        @Index(name = "idx_alerte_statut_date", columnList = "statut, ouverte_at")
})
public class Alerte {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    @Column(nullable = false)
    private Long regleId;

    @Column(length = 100, nullable = false)
    private String regleNom;

    @Enumerated(EnumType.STRING)
    @Column(length = 32, nullable = false)
    private Metrique metrique;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private Severite severite;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private StatutAlerte statut;

    @Column(length = 300, nullable = false)
    private String message;

    /** Valeur qui a déclenché l'alerte. */
    private double valeurDeclenchement;
    /** Dernière valeur observée tant que l'alerte est active. */
    private double derniereValeur;
    private Instant derniereObservationAt;

    @Column(name = "ouverte_at", nullable = false)
    private Instant ouverteAt;
    private Instant acquitteeAt;
    private Instant resolueAt;
    private Instant clotureeAt;
    private boolean resolutionAutomatique;
    @Column(length = 200)
    private String commentaireResolution;
    /** Intervention terminée sur ce problème (BF7) : citée à la résolution. */
    private Long interventionId;
    /** REGLE ou PREDICTION (BF8) ; null pour les alertes créées avant BF8, qui viennent toutes d'une règle. */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private TypeAlerte type;

    /** Alerte préventive : instant où l'IA a cessé de fournir des prédictions fraîches (null tant qu'elle en fournit). */
    private Instant predictionIndisponibleAt;

    protected Alerte() {
        // pour JPA
    }

    public Alerte(String porteurCode, RegleAlerte regle, double valeur, String message, Instant maintenant) {
        this.porteurCode = porteurCode;
        this.regleId = regle.getId();
        this.regleNom = regle.getNom();
        this.metrique = regle.getMetrique();
        this.severite = regle.getSeverite();
        this.statut = StatutAlerte.OUVERTE;
        this.message = message;
        this.valeurDeclenchement = valeur;
        this.derniereValeur = valeur;
        this.derniereObservationAt = maintenant;
        this.ouverteAt = maintenant;
        this.type = TypeAlerte.REGLE;
    }

    /**
     * Alerte préventive de l'IA (BF8) : sévérité MINEURE, sans règle (regleId 0). La métrique en cause décide des
     * filiales qui la voient.
     *
     * @param valeur autonomie prévue (h) ou risque (/100) qui a déclenché l'alerte
     */
    public static Alerte preventive(String porteurCode, Metrique metrique, String nom, double valeur, String message,
                                    Instant maintenant) {
        Alerte a = new Alerte();
        a.porteurCode = porteurCode;
        a.regleId = 0L;
        a.regleNom = nom;
        a.metrique = metrique;
        a.severite = Severite.MINEURE;
        a.statut = StatutAlerte.OUVERTE;
        a.message = message;
        a.valeurDeclenchement = valeur;
        a.derniereValeur = valeur;
        a.derniereObservationAt = maintenant;
        a.ouverteAt = maintenant;
        a.type = TypeAlerte.PREDICTION;
        return a;
    }

    /** La condition est toujours remplie : on garde la dernière valeur, sans rien diffuser. */
    public void observer(double valeur, Instant maintenant) {
        this.derniereValeur = valeur;
        this.derniereObservationAt = maintenant;
    }

    /**
     * Aucune prédiction fraîche depuis {@code minutes} minutes : l'alerte reste ouverte mais le dit dans son message,
     * pour qu'on ne la prenne pas pour un état confirmé. Sans effet si déjà signalée.
     */
    public boolean signalerPredictionIndisponible(Instant maintenant, long minutes) {
        if (predictionIndisponibleAt != null) {
            return false;
        }
        predictionIndisponibleAt = maintenant;
        String texte = "Prédiction indisponible depuis " + minutes + " min (dernier état connu) : " + message;
        message = texte.length() <= 300 ? texte : texte.substring(0, 299) + "…";
        return true;
    }

    /** Une prédiction fraîche est revenue. */
    public void predictionRetablie() {
        predictionIndisponibleAt = null;
    }

    /** Une intervention sur ce problème est terminée : la prochaine mesure dira s'il a disparu. */
    public void noterIntervention(Long interventionId) {
        this.interventionId = interventionId;
    }

    public void acquitter(Instant maintenant) {
        if (statut != StatutAlerte.OUVERTE) {
            throw new OperationRefuseeException("Seule une alerte ouverte peut être acquittée (alerte %d : %s)"
                    .formatted(id, statut));
        }
        statut = StatutAlerte.ACQUITTEE;
        acquitteeAt = maintenant;
    }

    /**
     * @param automatique true si le service l'a résolue (retour dans les seuils, maintenance, règle désactivée)
     */
    public void resoudre(Instant maintenant, boolean automatique, String commentaire) {
        if (!statut.estActif()) {
            throw new OperationRefuseeException("L'alerte %d est déjà %s".formatted(id, statut));
        }
        statut = StatutAlerte.RESOLUE;
        resolueAt = maintenant;
        resolutionAutomatique = automatique;
        commentaireResolution = commentaire;
    }

    public void cloturer(Instant maintenant) {
        if (statut != StatutAlerte.RESOLUE) {
            throw new OperationRefuseeException("Seule une alerte résolue peut être clôturée (alerte %d : %s)"
                    .formatted(id, statut));
        }
        statut = StatutAlerte.CLOTUREE;
        clotureeAt = maintenant;
    }

    /** La sévérité suit la règle tant que l'alerte est active. */
    public void changerSeverite(Severite nouvelle) {
        this.severite = nouvelle;
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public Long getRegleId() { return regleId; }
    public String getRegleNom() { return regleNom; }
    public Metrique getMetrique() { return metrique; }
    public Severite getSeverite() { return severite; }
    public StatutAlerte getStatut() { return statut; }
    public String getMessage() { return message; }
    public double getValeurDeclenchement() { return valeurDeclenchement; }
    public double getDerniereValeur() { return derniereValeur; }
    public Instant getDerniereObservationAt() { return derniereObservationAt; }
    public Instant getOuverteAt() { return ouverteAt; }
    public Instant getAcquitteeAt() { return acquitteeAt; }
    public Instant getResolueAt() { return resolueAt; }
    public Instant getClotureeAt() { return clotureeAt; }
    public boolean isResolutionAutomatique() { return resolutionAutomatique; }
    public String getCommentaireResolution() { return commentaireResolution; }
    public Long getInterventionId() { return interventionId; }
    public TypeAlerte getType() { return type == null ? TypeAlerte.REGLE : type; }
    public Instant getPredictionIndisponibleAt() { return predictionIndisponibleAt; }
    public boolean estPreventive() { return getType() == TypeAlerte.PREDICTION; }
}
