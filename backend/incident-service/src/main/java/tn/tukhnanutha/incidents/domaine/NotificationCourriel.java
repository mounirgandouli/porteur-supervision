package tn.tukhnanutha.incidents.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * E-mails d'un palier d'escalade pour un cycle d'ouverture. Les destinataires déjà servis sont mémorisés : après un
 * échec partiel, une reprise n'écrit qu'aux autres.
 */
@Entity
@Table(name = "notification_courriel", uniqueConstraints = @UniqueConstraint(name = "uk_notification_palier",
        columnNames = {"incident_id", "cycle_ouverture", "niveau"}))
public class NotificationCourriel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long incidentId;
    @Column(nullable = false)
    private int cycleOuverture;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private NiveauEscalade niveau;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutNotification statut;
    @Column(nullable = false)
    private int tentatives;
    @Column(length = 300)
    private String derniereErreur;
    @Column(length = 2000)
    private String destinatairesServis;
    @Column(nullable = false)
    private Instant creeLe;
    private Instant envoyeLe;

    protected NotificationCourriel() {
    }

    public NotificationCourriel(Long incidentId, int cycleOuverture, NiveauEscalade niveau, Instant creeLe) {
        this.incidentId = incidentId;
        this.cycleOuverture = cycleOuverture;
        this.niveau = niveau;
        this.statut = StatutNotification.A_ENVOYER;
        this.creeLe = creeLe;
    }

    public Set<String> servis() {
        if (destinatairesServis == null || destinatairesServis.isBlank()) {
            return new LinkedHashSet<>();
        }
        return new LinkedHashSet<>(Arrays.asList(destinatairesServis.split(",")));
    }

    /**
     * Enregistre le résultat d'une passe d'envoi.
     *
     * @param nouveauxServis destinataires atteints pendant cette passe
     * @param complet        tous les destinataires sont servis
     * @param erreur         dernière erreur rencontrée (sans contenu sensible), ou null
     */
    public void enregistrerPasse(Set<String> nouveauxServis, boolean complet, String erreur, int tentativesMax, Instant maintenant) {
        Set<String> tous = servis();
        tous.addAll(nouveauxServis);
        destinatairesServis = String.join(",", tous);
        if (complet) {
            statut = StatutNotification.ENVOYEE;
            envoyeLe = maintenant;
            derniereErreur = null;
            return;
        }
        tentatives++;
        derniereErreur = erreur == null ? null : (erreur.length() > 300 ? erreur.substring(0, 300) : erreur);
        if (tentatives >= tentativesMax) {
            statut = StatutNotification.ECHEC;
        }
    }

    public void marquerSansDestinataire() {
        statut = StatutNotification.SANS_DESTINATAIRE;
    }

    public Long getId() { return id; }
    public Long getIncidentId() { return incidentId; }
    public int getCycleOuverture() { return cycleOuverture; }
    public NiveauEscalade getNiveau() { return niveau; }
    public StatutNotification getStatut() { return statut; }
    public int getTentatives() { return tentatives; }
    public String getDerniereErreur() { return derniereErreur; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getEnvoyeLe() { return envoyeLe; }
}
