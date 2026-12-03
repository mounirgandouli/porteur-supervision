package tn.tukhnanutha.simulateur.modele;

import org.junit.jupiter.api.Test;

import tn.tukhnanutha.simulateur.mqtt.SeveritePanne;

import java.time.Instant;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class PanneBatterieForceeTest {

    @Test
    void la_batterie_reste_basse_en_plein_soleil_pendant_toute_la_panne() {
        for (SeveritePanne severite : SeveritePanne.values()) {
            PorteurVirtuel p = new PorteurVirtuel("TN-TEST-001", TypePorteur.A, "Tunis", 36.8, 10.18, 90, new Random(1));
            p.forcerPanne(Panne.BATTERIE, 1000, severite);
            double niveau = p.batteriePct();
            for (int i = 0; i < 200; i++) {
                // pas de 24 min simulées (x288), plein midi
                p.avancer(1440, Instant.parse("2026-01-01T12:00:00Z"), 12, new Random(i), 0);
                assertThat(p.batteriePct()).as(severite.name()).isLessThanOrEqualTo(niveau + 0.1);
            }
        }
    }
}
