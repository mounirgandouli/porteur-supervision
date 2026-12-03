package tn.tukhnanutha.incidents.service;

import java.util.function.Supplier;

/** Valeur recalculée au plus une fois par durée donnée ; en cas d'erreur (base indisponible), garde la dernière valeur. */
final class AvecCache {

    private AvecCache() {
    }

    static Supplier<Number> pendant(long dureeMs, Supplier<? extends Number> source) {
        return new Supplier<>() {
            private long calculeA = Long.MIN_VALUE;
            private Number valeur = 0;

            @Override
            public synchronized Number get() {
                long maintenant = System.nanoTime() / 1_000_000;
                if (calculeA == Long.MIN_VALUE || maintenant - calculeA >= dureeMs) {
                    try {
                        valeur = source.get();
                    } catch (RuntimeException e) {
                        // on garde la dernière valeur connue
                    }
                    calculeA = maintenant;
                }
                return valeur;
            }
        };
    }
}
