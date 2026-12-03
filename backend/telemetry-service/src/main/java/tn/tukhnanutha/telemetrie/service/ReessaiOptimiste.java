package tn.tukhnanutha.telemetrie.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;

import java.util.function.Supplier;

/**
 * Deux écritures concurrentes sur le même Porteur (une mesure MQTT et un événement Kafka) : la seconde à valider échoue
 * sur le numéro de version (@Version) et doit être rejouée en relisant l'état à jour, au lieu d'écraser l'autre.
 * À appeler hors de toute transaction : chaque essai ouvre la sienne.
 */
public final class ReessaiOptimiste {

    private static final Logger log = LoggerFactory.getLogger(ReessaiOptimiste.class);
    public static final int ESSAIS = 6;
    private static final long ATTENTE_MS = 5;

    private ReessaiOptimiste() {
    }

    public static <T> T executer(Supplier<T> operation) {
        for (int essai = 1; ; essai++) {
            try {
                return operation.get();
            } catch (OptimisticLockingFailureException e) {
                if (essai >= ESSAIS) {
                    throw e;
                }
                log.debug("Écriture concurrente sur un Porteur, nouvel essai {}/{}", essai + 1, ESSAIS);
                attendre(essai);
            }
        }
    }

    /** Courte attente croissante avec un peu d'aléa : un écrivain lent ne se fait pas dépasser indéfiniment. */
    private static void attendre(int essai) {
        try {
            Thread.sleep(ATTENTE_MS * essai + java.util.concurrent.ThreadLocalRandom.current().nextLong(ATTENTE_MS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Écriture interrompue", e);
        }
    }

    public static void executer(Runnable operation) {
        executer(() -> {
            operation.run();
            return null;
        });
    }
}
