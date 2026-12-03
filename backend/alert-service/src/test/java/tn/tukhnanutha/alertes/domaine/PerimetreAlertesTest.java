package tn.tukhnanutha.alertes.domaine;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PerimetreAlertesTest {

    @Test
    void chaqueFilialeVoitSesMetriques() {
        assertEquals(Set.of(Metrique.ECRAN_ACTIF), PerimetreAlertes.filiale(Filiale.TPUB).metriques());
        assertEquals(Set.of(Metrique.DEBIT_MBPS, Metrique.HORS_LIGNE), PerimetreAlertes.filiale(Filiale.AEROLINK).metriques());
        assertEquals(Set.of(Metrique.BATTERIE_PCT), PerimetreAlertes.filiale(Filiale.SPH_AIR).metriques());
        assertEquals(Set.of(Metrique.BATTERIE_PCT), PerimetreAlertes.filiale(Filiale.AXGEN).metriques());
    }

    @Test
    void uneFilialeSansMetriqueNeVoitRien() {
        assertTrue(PerimetreAlertes.filiale(Filiale.TDC).estVide());
        assertFalse(PerimetreAlertes.filiale(Filiale.TDC).inclut(Metrique.BATTERIE_PCT));
    }

    @Test
    void aneoVoitLaTemperatureEtTpotToutesLesAlertes() {
        assertEquals(Set.of(Metrique.TEMPERATURE_C), PerimetreAlertes.filiale(Filiale.ANEO).metriques());
        for (Metrique m : Metrique.values()) {
            assertTrue(PerimetreAlertes.filiale(Filiale.TPOT).inclut(m), "TPOT (exploitation) voit " + m);
        }
    }

    @Test
    void lePerimetreCompletInclutTout() {
        for (Metrique m : Metrique.values()) {
            assertTrue(PerimetreAlertes.TOUT.inclut(m));
            assertFalse(PerimetreAlertes.AUCUNE.inclut(m));
        }
        assertTrue(PerimetreAlertes.TOUT.estComplet());
    }

    @Test
    void lesMetriquesSansFilialeNeSontVuesQueDesProfilsGlobauxEtDeTpot() {
        for (Filiale f : Filiale.values()) {
            for (Metrique m : new Metrique[]{Metrique.CONSOMMATION_W, Metrique.UTILISATEURS_WIFI}) {
                assertEquals(f == Filiale.TPOT, PerimetreAlertes.filiale(f).inclut(m), f + " / " + m);
            }
        }
    }

    @Test
    void laFilialeDuJetonEstLueSansTenirCompteDeLaCasse() {
        assertEquals(Filiale.SPH_AIR, Filiale.depuis("sph_air").orElseThrow());
        assertTrue(Filiale.depuis("INCONNUE").isEmpty());
        assertTrue(Filiale.depuis(null).isEmpty());
    }
}
