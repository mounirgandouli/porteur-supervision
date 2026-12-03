package tn.tukhnanutha.campagnes.domaine;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Campagne d'affichage (règles sans Spring). Cycle : BROUILLON → PLANIFIEE → EN_COURS → TERMINEE, SUSPENDUE depuis
 * PLANIFIEE ou EN_COURS. À la validation, la liste d'écrans est résolue une fois et figée ; les conflits se calculent
 * sur cette liste.
 */
public class Campagne {

    public static final int TITRE_MIN = 3;
    public static final int TITRE_MAX = 120;
    public static final int CRENEAUX_MAX = 8;

    private Long id;
    private Long annonceurId;
    private String titre;
    private PeriodeCampagne periode;
    private List<Creneau> creneaux;
    private Ciblage ciblage;
    private StatutCampagne statut = StatutCampagne.BROUILLON;
    private List<String> ecransFiges = new ArrayList<>();
    private boolean avecVisuel;
    private Instant valideeLe;

    public Campagne(Long annonceurId, String titre, PeriodeCampagne periode, List<Creneau> creneaux, Ciblage ciblage,
                    LocalDate aujourdhui) {
        if (periode != null && periode.debut().isBefore(aujourdhui)) {
            throw new DonneesInvalidesException("La date de début ne peut pas être passée");
        }
        renseigner(annonceurId, titre, periode, creneaux, ciblage);
    }

    /** Reconstitution depuis la persistance (aucun contrôle de date). */
    public Campagne(Long id, Long annonceurId, String titre, PeriodeCampagne periode, List<Creneau> creneaux,
                    Ciblage ciblage, StatutCampagne statut, List<String> ecransFiges, boolean avecVisuel,
                    Instant valideeLe) {
        renseigner(annonceurId, titre, periode, creneaux, ciblage);
        this.id = id;
        this.statut = statut;
        this.ecransFiges = new ArrayList<>(ecransFiges);
        this.avecVisuel = avecVisuel;
        this.valideeLe = valideeLe;
    }

    private void renseigner(Long annonceurId, String titre, PeriodeCampagne periode, List<Creneau> creneaux,
                            Ciblage ciblage) {
        if (annonceurId == null) {
            throw new DonneesInvalidesException("L'annonceur est obligatoire");
        }
        String t = titre == null ? "" : titre.trim();
        if (t.length() < TITRE_MIN || t.length() > TITRE_MAX) {
            throw new DonneesInvalidesException("Le titre compte de " + TITRE_MIN + " à " + TITRE_MAX + " caractères");
        }
        if (periode == null) {
            throw new DonneesInvalidesException("La période est obligatoire");
        }
        if (creneaux == null || creneaux.isEmpty()) {
            throw new DonneesInvalidesException("Au moins un créneau horaire est obligatoire");
        }
        if (creneaux.size() > CRENEAUX_MAX) {
            throw new DonneesInvalidesException("Au plus " + CRENEAUX_MAX + " créneaux par campagne");
        }
        for (int i = 0; i < creneaux.size(); i++) {
            for (int j = i + 1; j < creneaux.size(); j++) {
                if (creneaux.get(i).chevauche(creneaux.get(j))) {
                    throw new DonneesInvalidesException("Les créneaux " + creneaux.get(i).libelle() + " et "
                            + creneaux.get(j).libelle() + " se chevauchent");
                }
            }
        }
        if (ciblage == null || ciblage.vide()) {
            throw new DonneesInvalidesException("Le ciblage est vide : choisissez des villes, des types ou des Porteurs");
        }
        this.annonceurId = annonceurId;
        this.titre = t;
        this.periode = periode;
        this.creneaux = List.copyOf(creneaux);
        this.ciblage = ciblage;
    }

    /** Modification complète, réservée au brouillon. */
    public void modifier(Long annonceurId, String titre, PeriodeCampagne periode, List<Creneau> creneaux,
                         Ciblage ciblage, LocalDate aujourdhui) {
        exiger(statut == StatutCampagne.BROUILLON,
                "Seul un brouillon peut être modifié : repassez la campagne en brouillon");
        if (periode != null && periode.debut().isBefore(aujourdhui)) {
            throw new DonneesInvalidesException("La date de début ne peut pas être passée");
        }
        renseigner(annonceurId, titre, periode, creneaux, ciblage);
    }

    /** Résolution et validation : la liste d'écrans est figée si aucun conflit n'est signalé. */
    public void valider(Collection<EcranParc> resolus, Collection<Conflit> conflits, Instant maintenant,
                        LocalDate aujourdhui) {
        exiger(statut == StatutCampagne.BROUILLON, "Seul un brouillon peut être validé");
        if (!avecVisuel) {
            throw new OperationRefuseeException("Téléversez le visuel avant de valider la campagne");
        }
        if (periode.fin().isBefore(aujourdhui)) {
            throw new OperationRefuseeException("La période de la campagne est déjà terminée");
        }
        if (resolus.isEmpty()) {
            throw new OperationRefuseeException("Aucun écran ne correspond au ciblage (types A, B, C en service ou prévus)");
        }
        if (!conflits.isEmpty()) {
            throw new ConflitsDetectesException(List.copyOf(conflits));
        }
        ecransFiges = resolus.stream().map(EcranParc::code).sorted().toList();
        statut = StatutCampagne.PLANIFIEE;
        valideeLe = maintenant;
        synchroniserAvecDate(aujourdhui);
    }

    /** PLANIFIEE → EN_COURS à la date de début ; PLANIFIEE/EN_COURS → TERMINEE après la date de fin. */
    public boolean synchroniserAvecDate(LocalDate jour) {
        StatutCampagne avant = statut;
        if (statut == StatutCampagne.PLANIFIEE || statut == StatutCampagne.EN_COURS) {
            if (jour.isAfter(periode.fin())) {
                statut = StatutCampagne.TERMINEE;
            } else if (!jour.isBefore(periode.debut())) {
                statut = StatutCampagne.EN_COURS;
            }
        }
        return statut != avant;
    }

    public void suspendre() {
        exiger(statut == StatutCampagne.PLANIFIEE || statut == StatutCampagne.EN_COURS,
                "Seule une campagne planifiée ou en cours peut être suspendue");
        statut = StatutCampagne.SUSPENDUE;
    }

    /** Reprise : retour à PLANIFIEE (puis EN_COURS si les dates s'y prêtent), conflits revérifiés. */
    public void reprendre(Collection<Conflit> conflits, LocalDate aujourdhui) {
        exiger(statut == StatutCampagne.SUSPENDUE, "Seule une campagne suspendue peut être reprise");
        if (periode.fin().isBefore(aujourdhui)) {
            throw new OperationRefuseeException("La période de la campagne est terminée : elle ne peut plus reprendre");
        }
        if (!conflits.isEmpty()) {
            throw new ConflitsDetectesException(List.copyOf(conflits));
        }
        statut = StatutCampagne.PLANIFIEE;
        synchroniserAvecDate(aujourdhui);
    }

    public void repasserEnBrouillon() {
        exiger(statut == StatutCampagne.PLANIFIEE || statut == StatutCampagne.SUSPENDUE,
                "Seule une campagne planifiée ou suspendue peut repasser en brouillon");
        statut = StatutCampagne.BROUILLON;
        ecransFiges = new ArrayList<>();
    }

    /** Prolongation de la date de fin d'une campagne en cours (conflits revérifiés sur la nouvelle période). */
    public void prolonger(LocalDate nouvelleFin, Collection<Conflit> conflits) {
        exiger(statut == StatutCampagne.EN_COURS, "Seule une campagne en cours peut être prolongée");
        if (nouvelleFin == null || !nouvelleFin.isAfter(periode.fin())) {
            throw new DonneesInvalidesException("La nouvelle date de fin doit suivre la date de fin actuelle");
        }
        PeriodeCampagne nouvelle = new PeriodeCampagne(periode.debut(), nouvelleFin);
        if (!conflits.isEmpty()) {
            throw new ConflitsDetectesException(List.copyOf(conflits));
        }
        periode = nouvelle;
    }

    public void visuelTeleverse() {
        exiger(statut == StatutCampagne.BROUILLON, "Le visuel ne se change que sur un brouillon");
        avecVisuel = true;
    }

    /** Un brouillon jamais validé peut être supprimé. */
    public boolean supprimable() {
        return statut == StatutCampagne.BROUILLON && valideeLe == null;
    }

    /** Vue « candidate » pour la détection de conflits ; {@code ecrans} = liste figée ou aperçu de la résolution. */
    public Candidat candidat(Collection<String> ecrans) {
        return new Candidat(id, periode, creneaux, ecrans);
    }

    public Candidat candidat() {
        return candidat(ecransFiges);
    }

    /** Campagne vue par le détecteur de conflits. */
    public record Candidat(Long id, PeriodeCampagne periode, List<Creneau> creneaux, Collection<String> ecrans) {
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new OperationRefuseeException(message);
        }
    }

    public Long id() { return id; }
    public Long annonceurId() { return annonceurId; }
    public String titre() { return titre; }
    public PeriodeCampagne periode() { return periode; }
    public List<Creneau> creneaux() { return creneaux; }
    public Ciblage ciblage() { return ciblage; }
    public StatutCampagne statut() { return statut; }
    public List<String> ecransFiges() { return List.copyOf(ecransFiges); }
    public boolean avecVisuel() { return avecVisuel; }
    public Instant valideeLe() { return valideeLe; }
}
