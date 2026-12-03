package tn.tukhnanutha.interventions.domaine;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Suivi d'un équipement logique (Porteur + domaine contrôlé), sans Spring ni JPA : tout part de données simples.
 *
 * <ul>
 *   <li><b>Pose courante</b> : l'événement le plus récent du journal (installation initiale ou remplacement) ; une
 *       pièce déclarée dans une ancienne intervention, sans événement correspondant, compte comme un remplacement.</li>
 *   <li><b>Défauts</b> : contrôles non conformes terminés après la pose courante (le contrôle qui a posé la pièce ne
 *       compte pas). Un <i>signalement</i> est un défaut ; une <i>réparation nécessaire</i> en est un cas plus grave.</li>
 *   <li><b>Remplacement recommandé</b> quand les seuils sont atteints ({@link Seuils}).</li>
 *   <li><b>Étape de suivi</b> ({@link EtatSuiviEquipement}) : remplacement planifié ou en cours ; sinon, après un
 *       remplacement, « à vérifier » puis « résolue » (contrôle conforme) ou « rouverte » (défaut revenu) ; sinon
 *       « à traiter » si la recommandation est active.</li>
 * </ul>
 */
public final class SuiviEquipement {

    private SuiviEquipement() {
    }

    /** Seuils de recommandation : par défaut 3 signalements ou 2 réparations nécessaires depuis la dernière pose. */
    public record Seuils(int signalements, int reparations) {
        public static final Seuils PAR_DEFAUT = new Seuils(3, 2);

        public Seuils {
            if (signalements < 1 || reparations < 1) {
                throw new IllegalArgumentException("Les seuils doivent valoir au moins 1");
            }
        }

        public boolean atteints(int nbSignalements, int nbReparations) {
            return nbSignalements >= signalements || nbReparations >= reparations;
        }
    }

    /** Événement du journal d'équipement (installation initiale inventoriée ou remplacement posé). */
    public record Pose(String porteurCode, DomaineControle domaine, ActionEquipement action, String reference,
                       String numeroSerie, String referencePrecedente, String seriePrecedente, Instant date,
                       Long interventionId, String acteur) {
    }

    /** Résultat d'un domaine dans un contrôle préventif terminé ; {@code piece} si une pièce a été posée. */
    public record Controle(String porteurCode, DomaineControle domaine, long interventionId, Instant dateFin,
                           ResultatControle resultat, String rapport, PieceRemplacee piece) {
    }

    /** Intervention de remplacement liée à la recommandation et encore ouverte. */
    public record RemplacementOuvert(String porteurCode, DomaineControle domaine, long interventionId, boolean enCours) {
    }

    public record Donnees(List<Pose> poses, List<Controle> controles, List<RemplacementOuvert> ouverts) {
        public Donnees {
            poses = List.copyOf(poses);
            controles = List.copyOf(controles);
            ouverts = List.copyOf(ouverts);
        }
    }

    public record EvenementJournal(Long interventionId, Instant date, String action, String resultat, String rapport,
                                   String referencePiece, String numeroSerie, String referencePrecedente,
                                   String numeroSeriePrecedent) {
    }

    public record Historique(String porteurCode, DomaineControle domaine, String referenceInstallee,
                             String numeroSerieInstalle, Instant dateInstallation, int signalements,
                             int reparationsNecessaires, Instant dernierSignalement, boolean remplacementRecommande,
                             String recommandation, EtatSuiviEquipement etatSuivi, Long interventionSuiviId,
                             List<EvenementJournal> journal, boolean inventorie) {
    }

    /** Un historique par équipement connu (journal ou contrôle), les plus signalés d'abord. */
    public static List<Historique> calculer(Donnees donnees, Seuils seuils) {
        Map<String, Key> cles = new LinkedHashMap<>();
        donnees.poses().forEach(p -> cles.putIfAbsent(p.porteurCode() + "|" + p.domaine(), new Key(p.porteurCode(), p.domaine())));
        donnees.controles().forEach(c -> cles.putIfAbsent(c.porteurCode() + "|" + c.domaine(), new Key(c.porteurCode(), c.domaine())));
        List<Historique> resultats = new ArrayList<>();
        for (Key cle : cles.values()) {
            resultats.add(calculerUn(cle, donnees, seuils));
        }
        resultats.sort(Comparator.comparingInt(Historique::signalements).reversed()
                .thenComparing(Historique::porteurCode).thenComparing(h -> h.domaine().name()));
        return resultats;
    }

    private record Key(String porteur, DomaineControle domaine) {
    }

    private static Historique calculerUn(Key cle, Donnees donnees, Seuils seuils) {
        List<Pose> poses = donnees.poses().stream()
                .filter(p -> p.porteurCode().equals(cle.porteur()) && p.domaine() == cle.domaine()).toList();
        List<Controle> controles = donnees.controles().stream()
                .filter(c -> c.porteurCode().equals(cle.porteur()) && c.domaine() == cle.domaine()).toList();
        Optional<RemplacementOuvert> ouvert = donnees.ouverts().stream()
                .filter(o -> o.porteurCode().equals(cle.porteur()) && o.domaine() == cle.domaine())
                .max(Comparator.comparingLong(RemplacementOuvert::interventionId));

        Pose courante = poseCourante(poses, controles);
        List<Controle> defauts = controles.stream()
                .filter(c -> c.resultat() != ResultatControle.CONFORME)
                .filter(c -> courante == null || (c.dateFin().isAfter(courante.date())
                        && !java.util.Objects.equals(courante.interventionId(), c.interventionId())))
                .toList();
        int signalements = defauts.size();
        int reparations = (int) defauts.stream().filter(c -> c.resultat() == ResultatControle.REPARATION_NECESSAIRE).count();
        boolean recommande = seuils.atteints(signalements, reparations);

        EtatEtId suivi = etatSuivi(courante, controles, ouvert, recommande);
        boolean active = recommande || suivi.etat() == EtatSuiviEquipement.REOUVERTE;
        Instant dernier = defauts.stream().map(Controle::dateFin).max(Instant::compareTo).orElse(null);
        String phrase = recommandation(suivi.etat(), active, suivi.interventionId(), seuils);
        if (courante == null && suivi.etat() != EtatSuiviEquipement.PLANIFIEE && suivi.etat() != EtatSuiviEquipement.EN_COURS) {
            phrase = nonInventorie(signalements, reparations, recommande, seuils);
        }
        return new Historique(cle.porteur(), cle.domaine(),
                courante == null ? null : courante.reference(), courante == null ? null : courante.numeroSerie(),
                courante == null ? null : courante.date(), signalements, reparations, dernier, active, phrase,
                suivi.etat(), suivi.interventionId(), journal(poses, controles), courante != null);
    }

    /**
     * Des contrôles existent mais aucune pièce n'a jamais été inventoriée pour ce Porteur et ce domaine : la ligne ne doit
     * pas se faire passer pour un équipement suivi (« pièce actuellement installée… »), et les défauts ne sont pas ignorés.
     */
    static String nonInventorie(int signalements, int reparations, boolean recommande, Seuils seuils) {
        String debut = "Équipement non inventorié : aucune pièce (référence, numéro de série, date de pose) n'a été enregistrée.";
        if (signalements == 0) {
            return debut + " Inventorier l'équipement pour suivre sa pose.";
        }
        String releve = " " + signalements + " défaut(s) dont " + reparations + " réparation(s) nécessaire(s) ont pourtant été relevés"
                + " : inventorier l'équipement pour que le suivi compte depuis sa pose.";
        // Quand le seuil est atteint, la phrase habituelle reste en tête : la recommandation ne dépend pas de l'inventaire.
        return recommande ? recommandation(EtatSuiviEquipement.A_TRAITER, true, null, seuils) + " " + debut + releve
                : debut + releve;
    }

    private static Pose poseCourante(List<Pose> poses, List<Controle> controles) {
        List<Pose> candidates = new ArrayList<>(poses);
        // Ancien format : pièce posée dans l'intervention mais sans événement dans le journal d'équipement.
        for (Controle c : controles) {
            boolean tracee = poses.stream().anyMatch(p -> p.action() == ActionEquipement.REMPLACEMENT
                    && java.util.Objects.equals(p.interventionId(), c.interventionId()));
            if (c.piece() != null && !tracee) {
                candidates.add(new Pose(c.porteurCode(), c.domaine(), ActionEquipement.REMPLACEMENT,
                        c.piece().getReference(), c.piece().getNumeroSerie(), null, null, c.dateFin(),
                        c.interventionId(), null));
            }
        }
        return candidates.stream().max(Comparator.comparing(Pose::date)
                .thenComparing(p -> p.interventionId() == null ? -1L : p.interventionId())).orElse(null);
    }

    private record EtatEtId(EtatSuiviEquipement etat, Long interventionId) {
    }

    private static EtatEtId etatSuivi(Pose courante, List<Controle> controles, Optional<RemplacementOuvert> ouvert,
                                      boolean recommande) {
        if (ouvert.isPresent()) {
            var o = ouvert.get();
            return new EtatEtId(o.enCours() ? EtatSuiviEquipement.EN_COURS : EtatSuiviEquipement.PLANIFIEE, o.interventionId());
        }
        if (courante != null && courante.action() == ActionEquipement.REMPLACEMENT) {
            Optional<Controle> suivi = controles.stream()
                    .filter(c -> !java.util.Objects.equals(courante.interventionId(), c.interventionId()))
                    .filter(c -> c.dateFin().isAfter(courante.date())
                            || (c.dateFin().equals(courante.date()) && courante.interventionId() != null
                                && c.interventionId() > courante.interventionId()))
                    .max(Comparator.comparing(Controle::dateFin).thenComparingLong(Controle::interventionId));
            if (suivi.isPresent()) {
                return new EtatEtId(suivi.get().resultat() == ResultatControle.CONFORME
                        ? EtatSuiviEquipement.RESOLUE : EtatSuiviEquipement.REOUVERTE, suivi.get().interventionId());
            }
            return new EtatEtId(EtatSuiviEquipement.A_VERIFIER, courante.interventionId());
        }
        return new EtatEtId(recommande ? EtatSuiviEquipement.A_TRAITER : EtatSuiviEquipement.SUIVI_NORMAL, null);
    }

    /** Phrase complète, numéro d'intervention compris : l'interface n'a rien à concaténer. */
    static String recommandation(EtatSuiviEquipement etat, boolean active, Long interventionId, Seuils seuils) {
        String numero = interventionId == null ? "" : " (intervention n° " + interventionId + ")";
        return switch (etat) {
            case PLANIFIEE -> "Remplacement planifié" + numero + ".";
            case EN_COURS -> "Remplacement en cours" + numero + ".";
            case A_VERIFIER -> "Pièce remplacée" + numero + " : planifier un contrôle préventif de suivi.";
            case RESOLUE -> "Contrôle de suivi conforme" + numero + " : recommandation résolue.";
            case REOUVERTE -> "Le défaut est revenu après le remplacement" + numero + " : recommandation rouverte.";
            case A_TRAITER -> "Défauts répétés (" + seuils.signalements() + " signalements ou " + seuils.reparations()
                    + " réparations nécessaires depuis la dernière pose) : planifier une intervention de remplacement.";
            case SUIVI_NORMAL -> active ? "Défauts répétés : planifier une intervention de remplacement."
                    : "Pièce actuellement installée, référence et numéro de série suivis.";
        };
    }

    private static List<EvenementJournal> journal(List<Pose> poses, List<Controle> controles) {
        List<EvenementJournal> journal = new ArrayList<>();
        Set<Long> controlesAvecPose = controles.stream().map(Controle::interventionId).collect(Collectors.toSet());
        for (Controle c : controles) {
            Pose pose = poses.stream().filter(p -> p.action() == ActionEquipement.REMPLACEMENT
                    && java.util.Objects.equals(p.interventionId(), c.interventionId())).findFirst().orElse(null);
            PieceRemplacee piece = c.piece();
            String reference = piece != null ? piece.getReference() : pose == null ? null : pose.reference();
            String serie = piece != null ? piece.getNumeroSerie() : pose == null ? null : pose.numeroSerie();
            journal.add(new EvenementJournal(c.interventionId(), c.dateFin(),
                    reference == null ? "CONTROLE" : "REMPLACEMENT", c.resultat().name(), c.rapport(), reference, serie,
                    pose == null ? null : pose.referencePrecedente(), pose == null ? null : pose.seriePrecedente()));
        }
        for (Pose p : poses) {
            if (p.action() == ActionEquipement.INSTALLATION_INITIALE) {
                journal.add(new EvenementJournal(null, p.date(), "INSTALLATION_INITIALE", null,
                        "Équipement initial inventorié par " + p.acteur(), p.reference(), p.numeroSerie(), null, null));
            } else if (p.interventionId() == null || !controlesAvecPose.contains(p.interventionId())) {
                journal.add(new EvenementJournal(p.interventionId(), p.date(), "REMPLACEMENT", null, null,
                        p.reference(), p.numeroSerie(), p.referencePrecedente(), p.seriePrecedente()));
            }
        }
        journal.sort(Comparator.comparing(EvenementJournal::date, Comparator.nullsLast(Comparator.reverseOrder())));
        return journal;
    }
}
