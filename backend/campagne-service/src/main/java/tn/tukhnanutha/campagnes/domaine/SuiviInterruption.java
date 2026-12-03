package tn.tukhnanutha.campagnes.domaine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Suivi des interruptions d'un couple (campagne, écran) : ouvre à la première évaluation défavorable, ferme au retour
 * des conditions, et enchaîne fermeture + ouverture quand la cause change. Les micro-coupures (moins de
 * {@code minimaleSimS} secondes simulées) sont comptées dans le temps non diffusé mais non listées.
 */
public class SuiviInterruption {

    public enum Type { DEBUT, FIN }

    /**
     * @param listee faux pour une micro-coupure (FIN seulement)
     */
    public record Transition(Type type, CauseInterruption cause, Instant debut, Instant fin, double dureeSimS,
                             boolean listee) {
        public Duration dureeReelle() {
            return fin == null ? Duration.ZERO : Duration.between(debut, fin);
        }
    }

    private final double minimaleSimS;
    private CauseInterruption causeCourante;
    private Instant debutCourant;
    private double simCumuleeDebut;

    public SuiviInterruption(double minimaleSimS) {
        this.minimaleSimS = minimaleSimS;
    }

    public Optional<CauseInterruption> interruptionOuverte() {
        return Optional.ofNullable(causeCourante);
    }

    public Instant debutInterruptionOuverte() {
        return debutCourant;
    }

    /**
     * @param cause           résultat de {@link EvaluateurDiffusion} (vide = diffuse) ; ignoré hors créneau (voir
     *                        {@link #horsCreneau}).
     * @param reel            instant réel de l'évaluation
     * @param simCumuleeS     secondes simulées cumulées de ce couple jusqu'ici (croissant)
     */
    public List<Transition> suivre(Optional<CauseInterruption> cause, Instant reel, double simCumuleeS) {
        List<Transition> r = new ArrayList<>();
        if (causeCourante != null && (cause.isEmpty() || cause.get() != causeCourante)) {
            r.add(fermer(reel, simCumuleeS));
        }
        if (cause.isPresent() && causeCourante == null) {
            causeCourante = cause.get();
            debutCourant = reel;
            simCumuleeDebut = simCumuleeS;
            r.add(new Transition(Type.DEBUT, causeCourante, reel, null, 0, true));
        }
        return r;
    }

    /** Le créneau s'achève (ou la campagne s'arrête) : une interruption ouverte est close. */
    public List<Transition> horsCreneau(Instant reel, double simCumuleeS) {
        return causeCourante == null ? List.of() : List.of(fermer(reel, simCumuleeS));
    }

    private Transition fermer(Instant reel, double simCumuleeS) {
        double duree = Math.max(0, simCumuleeS - simCumuleeDebut);
        Transition t = new Transition(Type.FIN, causeCourante, debutCourant, reel, duree, duree >= minimaleSimS);
        causeCourante = null;
        debutCourant = null;
        return t;
    }
}
