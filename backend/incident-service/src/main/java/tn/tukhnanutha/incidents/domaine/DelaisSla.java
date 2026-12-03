package tn.tukhnanutha.incidents.domaine;

import java.time.Duration;

/** Délais d'une priorité, en minutes réelles. */
public record DelaisSla(int acquittementMinutes, int resolutionMinutes) {

    public DelaisSla {
        if (acquittementMinutes <= 0 || resolutionMinutes <= 0) {
            throw new IllegalArgumentException("Les délais doivent être strictement positifs.");
        }
        if (resolutionMinutes <= acquittementMinutes) {
            throw new IllegalArgumentException("Le délai de résolution doit être supérieur au délai d'acquittement.");
        }
    }

    public Duration acquittement() {
        return Duration.ofMinutes(acquittementMinutes);
    }

    public Duration resolution() {
        return Duration.ofMinutes(resolutionMinutes);
    }
}
