package tn.tukhnanutha.campagnes.domaine;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Optional;

/**
 * Horloge de diffusion simulée (sans Spring) : mémorise la dernière heure simulée vue dans les mesures et l'instant
 * réel correspondant, estime l'accélération entre deux observations éloignées d'au moins 20 s réelles, puis
 * extrapole entre deux mesures. Sans observation récente, l'heure est inconnue : la diffusion est suspendue.
 */
public class HorlogeSimulee {

    private static final double JOUR_S = 86_400.0;
    private static final long ECART_ESTIMATION_S = 20;

    private final Duration peremption;
    private double acceleration;
    private double derniereSimS = Double.NaN;
    private Instant dernierReel;
    private double ancreSimS;
    private Instant ancreReel;

    public HorlogeSimulee(double accelerationInitiale, Duration peremption) {
        this.acceleration = accelerationInitiale;
        this.peremption = peremption;
    }

    /** Une mesure annonce l'heure simulée {@code heure} reçue à l'instant réel {@code reel}. */
    public synchronized void observer(LocalTime heure, Instant reel) {
        double simS = heure.toSecondOfDay();
        if (dernierReel != null && reel.isBefore(dernierReel)) {
            return;
        }
        if (ancreReel == null) {
            ancreSimS = simS;
            ancreReel = reel;
        } else {
            double reelS = Duration.between(ancreReel, reel).toMillis() / 1000.0;
            if (reelS >= ECART_ESTIMATION_S) {
                double simDelta = ((simS - ancreSimS) % JOUR_S + JOUR_S) % JOUR_S;
                double estimee = simDelta / reelS;
                // au-delà d'un tour complet entre deux ancres l'estimation serait ambiguë : on la garde telle quelle
                if (estimee >= 0.5 && estimee * reelS < JOUR_S) {
                    acceleration = estimee;
                }
                ancreSimS = simS;
                ancreReel = reel;
            }
        }
        derniereSimS = simS;
        dernierReel = reel;
    }

    /** Heure simulée estimée à {@code maintenant}, vide si aucune mesure récente. */
    public synchronized Optional<LocalTime> heureA(Instant maintenant) {
        return secondesDuJourA(maintenant).map(s -> LocalTime.ofSecondOfDay((long) (s % JOUR_S)));
    }

    public synchronized Optional<Double> secondesDuJourA(Instant maintenant) {
        if (dernierReel == null || Duration.between(dernierReel, maintenant).compareTo(peremption) > 0) {
            return Optional.empty();
        }
        double ecoule = Math.max(0, Duration.between(dernierReel, maintenant).toMillis() / 1000.0);
        return Optional.of((derniereSimS + ecoule * acceleration) % JOUR_S);
    }

    /** Secondes simulées écoulées entre deux instants réels consécutifs (0 si l'horloge est inconnue). */
    public synchronized double secondesSimulees(Instant de, Instant a) {
        if (secondesDuJourA(a).isEmpty() || !a.isAfter(de)) {
            return 0;
        }
        return Duration.between(de, a).toMillis() / 1000.0 * acceleration;
    }

    public synchronized double acceleration() {
        return acceleration;
    }
}
