package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Donnees.Transition;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Disponibilité d'un Porteur sur une fenêtre de temps, à partir des changements de statut.
 * <ul>
 *   <li>Seul compte le temps où le Porteur est EN_SERVICE au parc (maintenance, planification, retrait exclus).</li>
 *   <li>Le statut technique avant le premier changement connu est son « ancien statut » ; un Porteur sans changement
 *       est EN_SERVICE depuis sa première mesure. Avant sa première activité, rien n'est compté.</li>
 *   <li>Disponibilité = temps EN_SERVICE ÷ temps compté ; réseau = temps hors HORS_LIGNE ÷ temps compté.</li>
 * </ul>
 */
public final class CalculDisponibilite {

    private CalculDisponibilite() {
    }

    /** Temps compté (en service au parc), réparti par statut technique, en millisecondes. */
    public record Durees(long enService, long degrade, long horsLigne) {

        public static final Durees AUCUNE = new Durees(0, 0, 0);

        public long total() {
            return enService + degrade + horsLigne;
        }

        public Durees plus(Durees d) {
            return new Durees(enService + d.enService, degrade + d.degrade, horsLigne + d.horsLigne);
        }

        /** % du temps EN_SERVICE. */
        public Double taux() {
            return Point.pourcentage(enService, total());
        }

        public Double tauxDegrade() {
            return Point.pourcentage(degrade, total());
        }

        /** % du temps sans être HORS_LIGNE. */
        public Double tauxReseau() {
            return Point.pourcentage(enService + degrade, total());
        }
    }

    /**
     * @param statuts          changements de statut technique du Porteur, triés par instant
     * @param parc             changements de statut parc, triés par instant
     * @param premiereActivite instant de la première mesure reçue, ou null
     */
    public static Durees calculer(List<Transition> statuts, List<Transition> parc, Instant premiereActivite,
                                  Instant debut, Instant fin) {
        Instant depart = premiereActivite;
        if (!statuts.isEmpty() && (depart == null || statuts.get(0).instant().isBefore(depart))) {
            depart = statuts.get(0).instant();
        }
        if (depart == null) {
            return Durees.AUCUNE;
        }
        Instant a = depart.isAfter(debut) ? depart : debut;
        if (!a.isBefore(fin)) {
            return Durees.AUCUNE;
        }
        TreeSet<Instant> bornes = new TreeSet<>(List.of(a, fin));
        statuts.stream().map(Transition::instant).filter(t -> t.isAfter(a) && t.isBefore(fin)).forEach(bornes::add);
        parc.stream().map(Transition::instant).filter(t -> t.isAfter(a) && t.isBefore(fin)).forEach(bornes::add);

        long enService = 0, degrade = 0, horsLigne = 0;
        List<Instant> points = new ArrayList<>(bornes);
        for (int i = 0; i < points.size() - 1; i++) {
            Instant t = points.get(i);
            if (!"EN_SERVICE".equals(etatParc(parc, t))) {
                continue;
            }
            long duree = points.get(i + 1).toEpochMilli() - t.toEpochMilli();
            switch (etatTechnique(statuts, t)) {
                case "DEGRADE" -> degrade += duree;
                case "HORS_LIGNE" -> horsLigne += duree;
                default -> enService += duree;
            }
        }
        return new Durees(enService, degrade, horsLigne);
    }

    static String etatTechnique(List<Transition> statuts, Instant t) {
        if (statuts.isEmpty()) {
            return "EN_SERVICE";
        }
        Transition derniere = derniereAvant(statuts, t);
        if (derniere != null) {
            return derniere.nouveau();
        }
        String ancien = statuts.get(0).ancien();
        return ancien != null ? ancien : "EN_SERVICE";
    }

    /** Avant le premier événement du parc : PLANIFIE si c'est un ajout, sinon le Porteur était en service. */
    static String etatParc(List<Transition> parc, Instant t) {
        if (parc.isEmpty()) {
            return "EN_SERVICE";
        }
        Transition derniere = derniereAvant(parc, t);
        if (derniere != null) {
            return derniere.nouveau();
        }
        return "PLANIFIE".equals(parc.get(0).nouveau()) ? "PLANIFIE" : "EN_SERVICE";
    }

    private static Transition derniereAvant(List<Transition> transitions, Instant t) {
        Transition trouvee = null;
        for (Transition tr : transitions) {
            if (tr.instant().isAfter(t)) {
                break;
            }
            trouvee = tr;
        }
        return trouvee;
    }

    /** % des mesures avec l'écran allumé, parmi celles des Porteurs à écran. */
    public static Double tauxEcrans(List<Horaire> horaires) {
        long avecEcran = horaires.stream().mapToLong(Horaire::mesuresAvecEcran).sum();
        long allume = horaires.stream().mapToLong(Horaire::mesuresEcranActif).sum();
        return Point.pourcentage(allume, avecEcran);
    }
}
