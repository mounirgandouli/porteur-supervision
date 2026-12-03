package tn.tukhnanutha.interventions.domaine;

import jakarta.persistence.*;

import java.time.Instant;

/** Journal immuable d'installation ou de remplacement d'un équipement du Porteur. */
@Entity
@Table(name = "evenement_equipement",
        indexes = @Index(name = "idx_equipement_porte_domaine_date", columnList = "porteur_code,domaine,date_evenement"),
        // Une seule installation initiale par équipement : la colonne vaut TRUE pour elle et NULL pour les remplacements
        // (les NULL sont distincts dans une contrainte d'unicité). Même contrainte dans la migration Flyway V3.
        uniqueConstraints = @UniqueConstraint(name = "uq_equipement_installation_initiale",
                columnNames = {"porteur_code", "domaine", "installation_initiale"}))
public class EvenementEquipement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "porteur_code", length = 32, nullable = false)
    private String porteurCode;
    @Enumerated(EnumType.STRING) @Column(length = 16, nullable = false)
    private DomaineControle domaine;
    @Enumerated(EnumType.STRING) @Column(length = 24, nullable = false)
    private ActionEquipement action;
    @Column(length = 100, nullable = false)
    private String reference;
    @Column(name = "numero_serie", length = 120, nullable = false)
    private String numeroSerie;
    @Column(name = "reference_precedente", length = 100)
    private String referencePrecedente;
    @Column(name = "serie_precedente", length = 120)
    private String seriePrecedente;
    @Column(name = "date_evenement", nullable = false)
    private Instant dateEvenement;
    private Long interventionId;
    @Column(length = 100, nullable = false)
    private String acteur;
    @Column(name = "installation_initiale")
    private Boolean installationInitiale;

    protected EvenementEquipement() {}

    public EvenementEquipement(String code, DomaineControle domaine, ActionEquipement action, String reference,
                               String numeroSerie, String referencePrecedente, String seriePrecedente,
                               Instant date, Long interventionId, String acteur) {
        this.porteurCode = code;
        this.domaine = domaine;
        this.action = action;
        this.reference = reference;
        this.numeroSerie = numeroSerie;
        this.referencePrecedente = referencePrecedente;
        this.seriePrecedente = seriePrecedente;
        this.dateEvenement = date;
        this.interventionId = interventionId;
        this.acteur = acteur;
        this.installationInitiale = action == ActionEquipement.INSTALLATION_INITIALE ? Boolean.TRUE : null;
    }

    public Long getId() { return id; }
    public String getPorteurCode() { return porteurCode; }
    public DomaineControle getDomaine() { return domaine; }
    public ActionEquipement getAction() { return action; }
    public String getReference() { return reference; }
    public String getNumeroSerie() { return numeroSerie; }
    public String getReferencePrecedente() { return referencePrecedente; }
    public String getSeriePrecedente() { return seriePrecedente; }
    public Instant getDateEvenement() { return dateEvenement; }
    public Long getInterventionId() { return interventionId; }
    public String getActeur() { return acteur; }
}
