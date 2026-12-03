package tn.tukhnanutha.interventions.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Intervention d'un technicien sur un Porteur, et son cycle de vie :
 * PLANIFIEE → EN_COURS (le technicien démarre) → TERMINEE (avec un rapport) ; ANNULEE depuis PLANIFIEE ou EN_COURS.
 * Chaque transition interdite lève OperationRefuseeException avec le motif affiché à l'utilisateur.
 */
@Entity
@Table(name = "intervention", indexes = {
        @Index(name = "idx_intervention_porteur", columnList = "porteur_code, cree_le"),
        @Index(name = "idx_intervention_technicien", columnList = "technicien, statut")
})
public class Intervention {

    /** Un rapport doit dire ce qui a été fait : quelques mots au moins. */
    public static final int RAPPORT_MIN = 10;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;

    /** Alerte à l'origine de l'intervention (facultative) et sa métrique, recopiée pour le cloisonnement par filiale. */
    private Long alerteId;
    @Column(length = 32)
    private String alerteMetrique;

    /** Incident (BF11) à l'origine de l'intervention (facultatif) : suivi par le service Incidents. */
    private Long incidentId;

    /** Commande à distance échouée ou expirée à l'origine de l'intervention (facultative). */
    private Long commandeId;

    @Column(length = 120, nullable = false)
    private String titre;

    @Column(length = 2000)
    private String description;

    /** Null en base signifie CORRECTIVE pour les interventions créées avant l'ajout de cette fonction. */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private NatureIntervention nature = NatureIntervention.CORRECTIVE;

    /** Indique qu'elle traite une recommandation de remplacement (nullable pour compatibilité des anciennes lignes). */
    @Column(name = "remplacement_planifie")
    private Boolean remplacementPlanifie;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "intervention_domaine_controle", joinColumns = @JoinColumn(name = "intervention_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "domaine", length = 16)
    private Set<DomaineControle> domainesControle = EnumSet.noneOf(DomaineControle.class);

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "intervention_resultat_controle", joinColumns = @JoinColumn(name = "intervention_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "domaine", length = 16)
    @Enumerated(EnumType.STRING)
    @Column(name = "resultat", length = 24)
    private Map<DomaineControle, ResultatControle> resultatsControle = new EnumMap<>(DomaineControle.class);

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "intervention_piece_remplacee", joinColumns = @JoinColumn(name = "intervention_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "domaine", length = 16)
    private Map<DomaineControle, PieceRemplacee> piecesRemplacees = new EnumMap<>(DomaineControle.class);

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private Priorite priorite;

    /** Identifiant Keycloak (preferred_username) du technicien assigné, et son nom pour l'affichage. */
    @Column(length = 100)
    private String technicien;
    @Column(length = 200)
    private String technicienNom;

    @Column(nullable = false)
    private LocalDate datePrevue;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private StatutIntervention statut;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(length = 100, nullable = false)
    private String createur;

    private Instant dateDebut;
    private Instant dateFin;

    @Column(length = 4000)
    private String rapport;

    @Column(length = 500)
    private String motifAnnulation;

    protected Intervention() {
    }

    public Intervention(String porteurCode, String titre, String description, Priorite priorite, LocalDate datePrevue,
                        String createur, Instant creeLe) {
        this(porteurCode, titre, description, priorite, datePrevue, createur, creeLe,
                NatureIntervention.CORRECTIVE, Set.of());
    }

    public Intervention(String porteurCode, String titre, String description, Priorite priorite, LocalDate datePrevue,
                        String createur, Instant creeLe, NatureIntervention nature, Set<DomaineControle> domainesControle) {
        this(porteurCode, titre, description, priorite, datePrevue, createur, creeLe, nature, domainesControle, false);
    }

    public Intervention(String porteurCode, String titre, String description, Priorite priorite, LocalDate datePrevue,
                        String createur, Instant creeLe, NatureIntervention nature, Set<DomaineControle> domainesControle,
                        boolean remplacementPlanifie) {
        this.porteurCode = porteurCode;
        this.titre = titre;
        this.description = description;
        this.priorite = priorite;
        this.datePrevue = datePrevue;
        this.createur = createur;
        this.creeLe = creeLe;
        this.statut = StatutIntervention.PLANIFIEE;
        this.nature = nature == null ? NatureIntervention.CORRECTIVE : nature;
        this.remplacementPlanifie = remplacementPlanifie;
        this.domainesControle = domainesControle == null || domainesControle.isEmpty()
                ? EnumSet.noneOf(DomaineControle.class) : EnumSet.copyOf(domainesControle);
        verifierNatureEtDomaines();
    }

    public void lierAlerte(Long alerteId, String metrique) {
        this.alerteId = alerteId;
        this.alerteMetrique = metrique;
    }

    public void lierIncident(Long incidentId) {
        this.incidentId = incidentId;
    }

    public void lierCommande(Long commandeId) {
        this.commandeId = commandeId;
    }

    /** Assigner ou réassigner : seulement tant que l'intervention n'a pas démarré. */
    public void assigner(String technicien, String nom) {
        if (statut != StatutIntervention.PLANIFIEE) {
            throw new OperationRefuseeException("Seule une intervention planifiée peut être assignée (statut : " + statut + ")");
        }
        this.technicien = technicien;
        this.technicienNom = nom;
    }

    /** Le technicien assigné démarre l'intervention sur site. */
    public void demarrer(String par, Instant t) {
        verifierTechnicien(par);
        if (statut != StatutIntervention.PLANIFIEE) {
            throw new OperationRefuseeException("L'intervention ne peut pas démarrer : elle est " + libelle(statut));
        }
        statut = StatutIntervention.EN_COURS;
        dateDebut = t;
    }

    /**
     * Le technicien assigné termine l'intervention ; le rapport est obligatoire. Un contrôle préventif donne un
     * résultat par domaine contrôlé et, pour un domaine « réparation nécessaire », la pièce posée éventuelle ;
     * une intervention corrective n'en donne aucun.
     */
    public void terminer(String par, String rapport, Map<DomaineControle, ResultatControle> resultats,
                         Map<DomaineControle, PieceRemplacee> pieces, Instant t) {
        verifierTechnicien(par);
        if (statut != StatutIntervention.EN_COURS) {
            throw new OperationRefuseeException("Seule une intervention en cours peut être terminée (elle est "
                    + libelle(statut) + ")");
        }
        String texte = rapport == null ? "" : rapport.trim();
        if (texte.length() < RAPPORT_MIN) {
            throw new OperationRefuseeException("Le rapport d'intervention est obligatoire (" + RAPPORT_MIN
                    + " caractères au moins)");
        }
        Map<DomaineControle, ResultatControle> controles = resultats == null ? Map.of() : resultats;
        if (getNature() == NatureIntervention.PREVENTIVE) {
            if (!controles.keySet().equals(domainesControle)
                    || controles.values().stream().anyMatch(java.util.Objects::isNull)) {
                throw new OperationRefuseeException("Un résultat doit être choisi pour chaque domaine contrôlé");
            }
            resultatsControle = new EnumMap<>(controles);
            Map<DomaineControle, PieceRemplacee> remplacements = pieces == null ? Map.of() : pieces;
            if (!domainesControle.containsAll(remplacements.keySet()) || remplacements.entrySet().stream().anyMatch(e ->
                    e.getValue() == null || controles.get(e.getKey()) != ResultatControle.REPARATION_NECESSAIRE)) {
                throw new OperationRefuseeException("Une pièce ne peut être enregistrée que pour un domaine contrôlé signalé en réparation nécessaire");
            }
            piecesRemplacees = new EnumMap<>(DomaineControle.class);
            piecesRemplacees.putAll(remplacements);
        } else if (!controles.isEmpty()) {
            throw new OperationRefuseeException("Les résultats détaillés sont réservés aux contrôles préventifs");
        } else if (pieces != null && !pieces.isEmpty()) {
            throw new OperationRefuseeException("Le remplacement d'une pièce doit être lié à un contrôle préventif");
        }
        statut = StatutIntervention.TERMINEE;
        this.rapport = texte;
        dateFin = t;
    }

    private void verifierNatureEtDomaines() {
        if (nature == NatureIntervention.PREVENTIVE && domainesControle.isEmpty()) {
            throw new OperationRefuseeException("Un contrôle préventif doit sélectionner au moins un domaine");
        }
        if (nature == NatureIntervention.CORRECTIVE && !domainesControle.isEmpty()) {
            throw new OperationRefuseeException("Une intervention corrective ne sélectionne pas de domaines préventifs");
        }
    }

    public void annuler(String motif, Instant t) {
        if (!statut.estOuverte()) {
            throw new OperationRefuseeException("L'intervention est déjà " + libelle(statut));
        }
        statut = StatutIntervention.ANNULEE;
        motifAnnulation = motif == null || motif.isBlank() ? null : motif.trim();
        dateFin = t;
    }

    private void verifierTechnicien(String par) {
        if (technicien == null) {
            throw new OperationRefuseeException("Aucun technicien n'est assigné à cette intervention");
        }
        if (!technicien.equals(par)) {
            throw new OperationRefuseeException("Seul le technicien assigné (" + technicien + ") peut faire cette action");
        }
    }

    private static String libelle(StatutIntervention s) {
        return switch (s) {
            case PLANIFIEE -> "planifiée";
            case EN_COURS -> "en cours";
            case TERMINEE -> "terminée";
            case ANNULEE -> "annulée";
        };
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public Long getAlerteId() { return alerteId; }
    public Long getIncidentId() { return incidentId; }
    public String getAlerteMetrique() { return alerteMetrique; }
    public Long getCommandeId() { return commandeId; }
    public String getTitre() { return titre; }
    public String getDescription() { return description; }
    public NatureIntervention getNature() { return nature == null ? NatureIntervention.CORRECTIVE : nature; }
    public boolean isRemplacementPlanifie() { return Boolean.TRUE.equals(remplacementPlanifie); }
    public Set<DomaineControle> getDomainesControle() { return Set.copyOf(domainesControle); }
    public Map<DomaineControle, ResultatControle> getResultatsControle() { return Map.copyOf(resultatsControle); }
    public Map<DomaineControle, PieceRemplacee> getPiecesRemplacees() { return Map.copyOf(piecesRemplacees); }
    public Priorite getPriorite() { return priorite; }
    public String getTechnicien() { return technicien; }
    public String getTechnicienNom() { return technicienNom; }
    public LocalDate getDatePrevue() { return datePrevue; }
    public StatutIntervention getStatut() { return statut; }
    public Instant getCreeLe() { return creeLe; }
    public String getCreateur() { return createur; }
    public Instant getDateDebut() { return dateDebut; }
    public Instant getDateFin() { return dateFin; }
    public String getRapport() { return rapport; }
    public String getMotifAnnulation() { return motifAnnulation; }
}
