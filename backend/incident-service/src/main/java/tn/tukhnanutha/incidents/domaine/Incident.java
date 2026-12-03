package tn.tukhnanutha.incidents.domaine;

import jakarta.persistence.*;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Incident : regroupe les alertes d'un Porteur, porte la priorité et les échéances SLA (temps réel). Aucune
 * dépendance à Spring ni à l'horloge système : tous les instants sont fournis par l'appelant (horloge injectée).
 *
 * <p>Règles : la priorité est celle de la plus haute alerte de règle et ne baisse jamais ; une alerte préventive ne
 * la change pas et est remplacée par une alerte réelle du même domaine ; un incident résolu est rouvert par une
 * nouvelle alerte avant sa clôture, avec un compte à rebours complet (les dépassements passés restent acquis).
 */
@Entity
@Table(name = "incident", indexes = {
        @Index(name = "idx_incident_porteur", columnList = "porteur_code, id"),
        @Index(name = "idx_incident_statut", columnList = "statut")})
public class Incident {

    /** Un événement reçu avec plus de retard que cela (rejeu, démarrage) démarre son SLA à sa réception. */
    public static final Duration TOLERANCE_RETARD = Duration.ofMinutes(10);
    public static final int LONGUEUR_MIN_COMMENTAIRE = 10;
    public static final String SYSTEME = "système";

    /** Identifiant généré par la base ; le numéro lisible (INC-0042) en est dérivé. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 32)
    private String porteurCode;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutIncident statut;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Priorite priorite;
    @Column(nullable = false)
    private Instant creeLe;
    /** Début du compte à rebours du cycle courant (temps réel). */
    private Instant debutSla;
    private Instant echeanceAcquittement;
    private Instant echeanceResolution;
    private Instant acquitteLe;
    private String acquittePar;
    private Instant resoluLe;
    private String resoluPar;
    @Column(length = 2000)
    private String commentaireResolution;
    private Instant clotureLe;
    private int reouvertures;
    private boolean resolutionProposee;
    /** Vrai dès qu'un acquittement (resp. une résolution) a eu lieu après son échéance, tous cycles confondus. */
    private boolean acquittementManque;
    private boolean resolutionManquee;
    @Version
    private Long version;
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "incident_id", nullable = false)
    @OrderBy("id")
    private List<AlerteIncident> alertes = new ArrayList<>();
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "incident_id", nullable = false)
    @OrderBy("id")
    private List<InterventionLiee> interventions = new ArrayList<>();
    @ElementCollection
    @CollectionTable(name = "incident_evenement", joinColumns = @JoinColumn(name = "incident_id"))
    @OrderBy("instant")
    private List<EvenementIncident> evenements = new ArrayList<>();
    @ElementCollection
    @CollectionTable(name = "incident_escalade", joinColumns = @JoinColumn(name = "incident_id"))
    private List<Escalade> escalades = new ArrayList<>();

    protected Incident() {
    }

    /** Ouvre un incident à partir de la première alerte reçue (de règle ou préventive). */
    public static Incident ouvrir(String porteurCode, AlerteIncident premiere, Instant recuLe,
                                  ConfigurationSla sla) {
        if (!premiere.estActive()) {
            throw new OperationRefuseeException("Un incident ne s'ouvre pas sur une alerte déjà résolue.");
        }
        Incident i = new Incident();
        i.porteurCode = porteurCode;
        i.statut = StatutIncident.OUVERT;
        i.creeLe = recuLe;
        i.alertes.add(premiere);
        i.priorite = premiere.estPreventive() ? Priorite.BASSE : Priorite.depuis(premiere.getSeverite());
        i.demarrerCycle(debutDe(premiere, recuLe), sla);
        i.noter(TypeEvenement.OUVERTURE, SYSTEME, "Incident ouvert sur " + porteurCode + " par l'alerte « "
                + premiere.getMessage() + " » (priorité " + libelle(i.priorite) + ").", recuLe);
        return i;
    }

    // ------------------------------------------------------------------ alertes

    public boolean contient(Long alerteId) {
        return trouverAlerte(alerteId).isPresent();
    }

    /**
     * Prend en compte une alerte reçue : nouvelle (rattachée, avec rouverture éventuelle) ou déjà connue (mise à jour
     * de son statut, sans jamais rouvrir). Renvoie ce qui s'est passé.
     */
    public Accueil accueillir(AlerteIncident alerte, Instant recuLe, ConfigurationSla sla) {
        if (statut == StatutIncident.CLOTURE) {
            throw new OperationRefuseeException("L'incident " + getNumero() + " est clôturé : une nouvelle alerte ouvre un autre incident.");
        }
        Optional<AlerteIncident> connue = trouverAlerte(alerte.getAlerteId());
        if (connue.isPresent()) {
            boolean change = connue.get().mettreAJour(alerte.getStatut(), alerte.getResolueLe());
            if (change && !alerte.estActive()) {
                noter(TypeEvenement.ALERTE_RESOLUE, SYSTEME, "Alerte « " + alerte.getMessage() + " » résolue.", recuLe);
            }
            reevaluerProposition(recuLe);
            return Accueil.MISE_A_JOUR;
        }
        // Une alerte ouverte avant la résolution (événement ancien rejoué, reçu en retard) ne prouve aucune nouvelle panne :
        // elle est rattachée, jamais cause de réouverture.
        boolean anterieureALaResolution = resoluLe != null && alerte.getOuverteLe() != null
                && alerte.getOuverteLe().isBefore(resoluLe);
        boolean rouvrir = statut == StatutIncident.RESOLU && alerte.estActive() && !anterieureALaResolution;
        alertes.add(alerte);
        noter(TypeEvenement.ALERTE_RATTACHEE, SYSTEME, "Alerte « " + alerte.getMessage() + " » rattachée"
                + (alerte.estPreventive() ? " (alerte préventive de l'IA)" : "")
                + (statut == StatutIncident.RESOLU && anterieureALaResolution && alerte.estActive()
                ? " ; elle est antérieure à la résolution : l'incident n'est pas rouvert." : "."), recuLe);
        if (!alerte.estPreventive()) {
            remplacerPreventives(alerte, recuLe);
            relever(alerte, recuLe, sla);
        }
        if (rouvrir) {
            rouvrir(recuLe, sla);
            reevaluerProposition(recuLe);
            return Accueil.ROUVERT;
        }
        reevaluerProposition(recuLe);
        return Accueil.RATTACHEE;
    }

    private void remplacerPreventives(AlerteIncident reelle, Instant maintenant) {
        for (AlerteIncident a : alertes) {
            if (a.estPreventive() && !a.estRemplacee() && a.getMetrique().equals(reelle.getMetrique())) {
                a.remplacerPar(reelle.getAlerteId());
                noter(TypeEvenement.ALERTE_REMPLACEE, SYSTEME, "L'alerte préventive « " + a.getMessage()
                        + " » est remplacée par l'alerte réelle « " + reelle.getMessage() + " ».", maintenant);
            }
        }
    }

    /** Relève la priorité si l'alerte de règle est plus grave ; ne la baisse jamais. */
    private void relever(AlerteIncident reelle, Instant recuLe, ConfigurationSla sla) {
        Priorite candidate = Priorite.depuis(reelle.getSeverite());
        boolean premiereReelle = alertes.stream().filter(a -> !a.estPreventive()).count() == 1;
        if (candidate.compareTo(priorite) <= 0 && !premiereReelle) {
            return;
        }
        Priorite ancienne = priorite;
        if (candidate.compareTo(priorite) > 0) {
            priorite = candidate;
        }
        if (premiereReelle && ancienne == Priorite.BASSE) {
            // la panne réelle commence à cette alerte : le compte à rebours repart d'elle
            debutSla = debutDe(reelle, recuLe);
        }
        if (priorite != ancienne) {
            recalculerEcheances(sla);
            noter(TypeEvenement.PRIORITE_RELEVEE, SYSTEME, "Priorité relevée de " + libelle(ancienne) + " à "
                    + libelle(priorite) + " : nouvelles échéances SLA.", recuLe);
        }
    }

    // ------------------------------------------------------------------ actions

    /** Acquittement par un opérateur : seulement depuis OUVERT. */
    public void acquitter(String auteur, Instant maintenant) {
        if (statut != StatutIncident.OUVERT) {
            throw new OperationRefuseeException("Seul un incident ouvert peut être acquitté (statut actuel : "
                    + libelleStatut(statut) + ").");
        }
        enregistrerAcquittement(auteur, maintenant);
        statut = StatutIncident.ACQUITTE;
        noter(TypeEvenement.ACQUITTEMENT, auteur, "Incident acquitté par " + auteur + ".", maintenant);
        reevaluerProposition(maintenant);
    }

    /**
     * Prend en compte l'état d'une intervention liée. Renvoie false si l'incident est déjà résolu ou clôturé (l'événement
     * est alors ignoré).
     */
    public boolean suivreIntervention(Long interventionId, String technicien, StatutIntervention nouveau,
                                      String auteur, Instant maintenant) {
        if (!statut.estActif()) {
            return false;
        }
        Optional<InterventionLiee> existante = interventions.stream()
                .filter(i -> i.getInterventionId().equals(interventionId)).findFirst();
        if (existante.isPresent()) {
            if (existante.get().mettreAJour(technicien, nouveau)) {
                noter(TypeEvenement.INTERVENTION, SYSTEME, "Intervention n° " + interventionId + " : "
                        + libelleIntervention(nouveau) + ".", maintenant);
            }
        } else {
            interventions.add(new InterventionLiee(interventionId, technicien, nouveau));
            noter(TypeEvenement.INTERVENTION, SYSTEME, "Intervention n° " + interventionId + " liée à l'incident"
                    + (technicien != null ? " (technicien " + technicien + ")" : "") + " : "
                    + libelleIntervention(nouveau) + ".", maintenant);
        }
        boolean ouverte = interventions.stream().anyMatch(i -> i.getStatut().estOuverte());
        boolean terminee = interventions.stream().anyMatch(i -> i.getStatut() == StatutIntervention.TERMINEE);
        if (ouverte && (statut == StatutIncident.OUVERT || statut == StatutIncident.ACQUITTE)) {
            if (statut == StatutIncident.OUVERT) {
                enregistrerAcquittement(auteur, maintenant);
                noter(TypeEvenement.ACQUITTEMENT, auteur, "Incident acquitté à la création de l'intervention.", maintenant);
            }
            statut = StatutIncident.EN_INTERVENTION;
        } else if (!ouverte && !terminee && statut == StatutIncident.EN_INTERVENTION) {
            statut = StatutIncident.ACQUITTE; // toutes les interventions ont été annulées
        }
        reevaluerProposition(maintenant);
        return true;
    }

    /**
     * Résolution par un opérateur, avec un commentaire d'au moins 10 caractères : depuis ACQUITTE ou EN_INTERVENTION,
     * ou depuis OUVERT lorsque la résolution est proposée (toutes les alertes résolues, aucune intervention en cours) ;
     * l'acquittement manqué reste alors compté comme manqué si son échéance est passée.
     */
    public void resoudre(String auteur, String commentaire, Instant maintenant) {
        boolean sansAcquittement = statut == StatutIncident.OUVERT && resolutionProposee;
        if (statut != StatutIncident.ACQUITTE && statut != StatutIncident.EN_INTERVENTION && !sansAcquittement) {
            throw new OperationRefuseeException(statut == StatutIncident.OUVERT
                    ? "Un incident ouvert ne peut être résolu sans acquittement que si toutes ses alertes sont résolues "
                    + "et qu'aucune intervention n'est en cours."
                    : "Seul un incident acquitté ou en intervention peut être résolu (statut actuel : "
                    + libelleStatut(statut) + ").");
        }
        if (commentaire == null || commentaire.trim().length() < LONGUEUR_MIN_COMMENTAIRE) {
            throw new OperationRefuseeException("Le commentaire de résolution doit comporter au moins "
                    + LONGUEUR_MIN_COMMENTAIRE + " caractères.");
        }
        if (sansAcquittement && maintenant.isAfter(echeanceAcquittement)) {
            acquittementManque = true;
        }
        statut = StatutIncident.RESOLU;
        resoluLe = maintenant;
        resoluPar = auteur;
        commentaireResolution = commentaire.trim();
        resolutionProposee = false;
        if (maintenant.isAfter(echeanceResolution)) {
            resolutionManquee = true;
        }
        noter(TypeEvenement.RESOLUTION, auteur, "Incident résolu par " + auteur + " : " + commentaireResolution, maintenant);
    }

    /** Clôture automatique, {@code delai} après la résolution. Renvoie false si ce n'est pas encore le moment. */
    public boolean cloturer(Duration delai, Instant maintenant) {
        if (!peutEtreCloture(delai, maintenant)) {
            return false;
        }
        statut = StatutIncident.CLOTURE;
        clotureLe = maintenant;
        noter(TypeEvenement.CLOTURE, SYSTEME, "Incident clôturé automatiquement : la panne n'est pas revenue.", maintenant);
        return true;
    }

    public boolean peutEtreCloture(Duration delai, Instant maintenant) {
        return statut == StatutIncident.RESOLU && !maintenant.isBefore(resoluLe.plus(delai));
    }

    /** Ajoute une ligne à la chronologie (commentaire d'opérateur, escalade...). */
    public void noter(TypeEvenement type, String auteur, String detail, Instant instant) {
        evenements.add(new EvenementIncident(instant, type, auteur, detail));
    }

    // ------------------------------------------------------------------ escalade

    /** Paliers déjà notifiés pour le cycle courant (une réouverture ouvre un nouveau cycle). */
    public Set<NiveauEscalade> paliersEmis() {
        Set<NiveauEscalade> emis = EnumSet.noneOf(NiveauEscalade.class);
        for (Escalade e : escalades) {
            if (e.cycleOuverture() == reouvertures) {
                emis.add(e.niveau());
            }
        }
        return emis;
    }

    public void enregistrerEscalade(NiveauEscalade niveau, Instant maintenant) {
        escalades.add(new Escalade(reouvertures, niveau, maintenant));
        String detail = switch (niveau) {
            case RAPPEL -> "Rappel envoyé aux opérateurs : les deux tiers du délai d'acquittement sont écoulés.";
            case ESCALADE_1 -> "Escalade de niveau 1 : le délai d'acquittement est dépassé, le responsable TPOT est prévenu.";
            case ESCALADE_2 -> "Escalade de niveau 2 : le délai de résolution est dépassé, la Direction est prévenue.";
        };
        noter(TypeEvenement.ESCALADE, SYSTEME, detail, maintenant);
    }

    /** Plus haut niveau d'escalade atteint (ESCALADE_1 ou ESCALADE_2, tous cycles confondus), ou null. */
    public NiveauEscalade escaladeMax() {
        NiveauEscalade max = null;
        for (Escalade e : escalades) {
            if (e.niveau() != NiveauEscalade.RAPPEL && (max == null || e.niveau().compareTo(max) > 0)) {
                max = e.niveau();
            }
        }
        return max;
    }

    /** Plus haut niveau d'escalade (ESCALADE_1 ou ESCALADE_2) du cycle en cours seulement, ou null : c'est celui qu'on affiche. */
    public NiveauEscalade escaladeDuCycle() {
        NiveauEscalade max = null;
        for (Escalade e : escalades) {
            if (e.cycleOuverture() == reouvertures && e.niveau() != NiveauEscalade.RAPPEL
                    && (max == null || e.niveau().compareTo(max) > 0)) {
                max = e.niveau();
            }
        }
        return max;
    }

    // ------------------------------------------------------------------ internes

    private void rouvrir(Instant recuLe, ConfigurationSla sla) {
        statut = StatutIncident.OUVERT;
        reouvertures++;
        acquitteLe = null;
        acquittePar = null;
        resoluLe = null;
        resoluPar = null;
        commentaireResolution = null;
        resolutionProposee = false;
        demarrerCycle(recuLe, sla);
        noter(TypeEvenement.REOUVERTURE, SYSTEME, "Incident rouvert : la panne est revenue (réouverture n° "
                + reouvertures + "). Nouveaux délais SLA.", recuLe);
    }

    private void enregistrerAcquittement(String auteur, Instant maintenant) {
        acquitteLe = maintenant;
        acquittePar = auteur;
        if (maintenant.isAfter(echeanceAcquittement)) {
            acquittementManque = true;
        }
    }

    private void demarrerCycle(Instant debut, ConfigurationSla sla) {
        debutSla = debut;
        recalculerEcheances(sla);
    }

    private void recalculerEcheances(ConfigurationSla sla) {
        DelaisSla d = sla.delais(priorite);
        echeanceAcquittement = debutSla.plus(d.acquittement());
        echeanceResolution = debutSla.plus(d.resolution());
    }

    private static Instant debutDe(AlerteIncident alerte, Instant recuLe) {
        return recuLe.isAfter(alerte.getOuverteLe().plus(TOLERANCE_RETARD)) ? recuLe : alerte.getOuverteLe();
    }

    /** Recalcule la proposition de résolution (réparation au démarrage des incidents créés avant cette règle). */
    public void actualiserProposition(Instant maintenant) {
        reevaluerProposition(maintenant);
    }

    /** Propose la résolution quand les alertes pertinentes sont résolues et qu'aucune intervention n'est en cours. */
    private void reevaluerProposition(Instant maintenant) {
        boolean candidat = statut.estActif(); // y compris OUVERT : un incident jamais acquitté est proposé aussi
        boolean propose = false;
        if (candidat) {
            List<AlerteIncident> comptees = alertes.stream().filter(a -> !a.estRemplacee()).toList();
            List<AlerteIncident> reelles = comptees.stream().filter(a -> !a.estPreventive()).toList();
            List<AlerteIncident> pertinentes = reelles.isEmpty() ? comptees : reelles;
            boolean alertesResolues = !pertinentes.isEmpty() && pertinentes.stream().noneMatch(AlerteIncident::estActive);
            boolean interventionOuverte = interventions.stream().anyMatch(i -> i.getStatut().estOuverte());
            boolean aucuneTerminee = !interventions.isEmpty()
                    && interventions.stream().noneMatch(i -> i.getStatut() == StatutIntervention.TERMINEE);
            propose = alertesResolues && !interventionOuverte && !aucuneTerminee;
        }
        if (propose && !resolutionProposee) {
            noter(TypeEvenement.RESOLUTION_PROPOSEE, SYSTEME,
                    "Résolution proposée : toutes les alertes sont résolues et aucune intervention n'est en cours. "
                            + "Les escalades restantes sont arrêtées.",
                    maintenant);
        }
        resolutionProposee = propose;
    }

    private Optional<AlerteIncident> trouverAlerte(Long alerteId) {
        return alertes.stream().filter(a -> a.getAlerteId().equals(alerteId)).findFirst();
    }

    // ------------------------------------------------------------------ SLA

    /** Secondes avant l'échéance d'acquittement (négatif = dépassé) ; null si l'incident est déjà acquitté ou terminé. */
    public Long restantAcquittementSecondes(Instant maintenant) {
        if (acquitteLe != null || !statut.estActif()) {
            return null;
        }
        return Duration.between(maintenant, echeanceAcquittement).getSeconds();
    }

    /** Secondes avant l'échéance de résolution (négatif = dépassé) ; null si l'incident est résolu ou clôturé. */
    public Long restantResolutionSecondes(Instant maintenant) {
        if (!statut.estActif()) {
            return null;
        }
        return Duration.between(maintenant, echeanceResolution).getSeconds();
    }

    /** true = respecté, false = manqué (déjà ou à ce jour), null = pas encore déterminable. */
    public Boolean slaAcquittementRespecte(Instant maintenant) {
        if (acquittementManque) {
            return false;
        }
        if (acquitteLe != null) {
            return true;
        }
        return maintenant.isAfter(echeanceAcquittement) ? Boolean.FALSE : null;
    }

    public Boolean slaResolutionRespecte(Instant maintenant) {
        if (resolutionManquee) {
            return false;
        }
        if (resoluLe != null) {
            return true;
        }
        return maintenant.isAfter(echeanceResolution) ? Boolean.FALSE : null;
    }

    // ------------------------------------------------------------------ libellés

    public static String libelle(Priorite p) {
        return switch (p) {
            case CRITIQUE -> "Critique";
            case HAUTE -> "Haute";
            case MOYENNE -> "Moyenne";
            case BASSE -> "Basse";
        };
    }

    public static String libelleStatut(StatutIncident s) {
        return switch (s) {
            case OUVERT -> "Ouvert";
            case ACQUITTE -> "Acquitté";
            case EN_INTERVENTION -> "En intervention";
            case RESOLU -> "Résolu";
            case CLOTURE -> "Clôturé";
        };
    }

    private static String libelleIntervention(StatutIntervention s) {
        return switch (s) {
            case PLANIFIEE -> "planifiée";
            case EN_COURS -> "en cours";
            case TERMINEE -> "terminée";
            case ANNULEE -> "annulée";
        };
    }

    /** Résultat de {@link #accueillir}. */
    public enum Accueil {
        RATTACHEE,
        ROUVERT,
        MISE_A_JOUR
    }

    // ------------------------------------------------------------------ accès

    public Long getId() { return id; }
    /** Numéro lisible, dérivé de l'identifiant : INC-0042 (null tant que l'incident n'est pas enregistré). */
    public String getNumero() { return id == null ? null : NumeroIncident.formater(id); }
    public String getPorteurCode() { return porteurCode; }
    public StatutIncident getStatut() { return statut; }
    public Priorite getPriorite() { return priorite; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getDebutSla() { return debutSla; }
    public Instant getEcheanceAcquittement() { return echeanceAcquittement; }
    public Instant getEcheanceResolution() { return echeanceResolution; }
    public Instant getAcquitteLe() { return acquitteLe; }
    public String getAcquittePar() { return acquittePar; }
    public Instant getResoluLe() { return resoluLe; }
    public String getResoluPar() { return resoluPar; }
    public String getCommentaireResolution() { return commentaireResolution; }
    public Instant getClotureLe() { return clotureLe; }
    public int getReouvertures() { return reouvertures; }
    public boolean isResolutionProposee() { return resolutionProposee; }
    public boolean isAcquittementManque() { return acquittementManque; }
    public boolean isResolutionManquee() { return resolutionManquee; }
    public List<AlerteIncident> getAlertes() { return Collections.unmodifiableList(alertes); }
    public List<InterventionLiee> getInterventions() { return Collections.unmodifiableList(interventions); }
    public List<EvenementIncident> getEvenements() { return Collections.unmodifiableList(evenements); }
    public List<Escalade> getEscalades() { return Collections.unmodifiableList(escalades); }
}
