package tn.tukhnanutha.alertes.domaine;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.alertes.kafka.PredictionRecue;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class FraicheurPredictionTest {
    @Test void limiteExacteEtCompatibiliteDesAnciensMessagesDates() {
        Instant mesure = Instant.parse("2026-11-01T12:00:00Z");
        var p = new PredictionRecue("TN-TST-001", 2.0, 80, "BATTERIE_PCT", "Test",
                mesure, null, null, null, null);
        assertTrue(p.estActuelle(mesure.plusSeconds(60), 60));
        assertFalse(p.estActuelle(mesure.plusSeconds(60).plusNanos(1), 60));
        assertTrue(p.estActuelle(mesure.minusSeconds(5), 60), "écart d'horloge toléré");
        assertFalse(p.estActuelle(mesure.minusSeconds(6), 60));
        var sansDate = new PredictionRecue("TN-TST-001", 2.0, 80, "BATTERIE_PCT", "Test",
                null, null, null, null, null);
        assertFalse(sansDate.estActuelle(mesure, 60));
    }
}
