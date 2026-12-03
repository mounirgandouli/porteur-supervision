package tn.tukhnanutha.rapports.kafka;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Écouteurs parallèles : un conflit de clé (même Porteur créé par deux topics) est rejoué, rien ne remonte à Kafka. */
class AbonnesRapportsTest {

    @Test
    void unConflitDeCleEstRejoue() {
        AtomicInteger essais = new AtomicInteger();
        AbonnesRapports.proteger("mesures", () -> {
            if (essais.incrementAndGet() == 1) {
                throw new DataIntegrityViolationException("duplicate key porteur_rapport_pkey");
            }
        });
        assertEquals(2, essais.get(), "la transaction annulée est rejouée une fois");
    }

    @Test
    void lesEssaisSontBornesEtAucuneExceptionNeRemonte() {
        AtomicInteger essais = new AtomicInteger();
        assertDoesNotThrow(() -> AbonnesRapports.proteger("parc", () -> {
            essais.incrementAndGet();
            throw new DataIntegrityViolationException("toujours en conflit");
        }));
        assertEquals(AbonnesRapports.ESSAIS, essais.get());

        AtomicInteger autre = new AtomicInteger();
        assertDoesNotThrow(() -> AbonnesRapports.proteger("alertes", () -> {
            autre.incrementAndGet();
            throw new IllegalStateException("message illisible");
        }));
        assertEquals(1, autre.get(), "une autre erreur n'est pas rejouée");
    }
}
