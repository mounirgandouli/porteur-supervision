package tn.tukhnanutha.telemetrie.domaine;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PerimetreRaisonsTest {

    private static final Instant T0 = Instant.parse("2026-10-30T09:00:00Z");

    private static final List<AlerteActive> ALERTES = List.of(
            new AlerteActive(1L, "TN-SOU-001", "BATTERIE_PCT", Severite.MAJEURE, "Batterie faible", T0),
            new AlerteActive(2L, "TN-SOU-001", "ECRAN_ACTIF", Severite.MAJEURE, "Écran éteint", T0.plusSeconds(60)),
            new AlerteActive(3L, "TN-SOU-001", "DEBIT_MBPS", Severite.MINEURE, "Débit faible", T0),
            new AlerteActive(4L, "TN-SOU-001", "TEMPERATURE_C", Severite.CRITIQUE, "Surchauffe", T0));
    private static final List<String> TOUTES = EvaluateurStatut.raisons(ALERTES);

    @Test
    void chaqueFilialeNeVoitQueSesRaisons() {
        assertEquals(List.of("Écran éteint"),
                PerimetreRaisons.filiale(Filiale.TPUB).filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
        assertEquals(List.of("Débit faible"),
                PerimetreRaisons.filiale(Filiale.AEROLINK).filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
        assertEquals(List.of("Batterie faible"),
                PerimetreRaisons.filiale(Filiale.SPH_AIR).filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
        assertEquals(List.of("Batterie faible"),
                PerimetreRaisons.filiale(Filiale.AXGEN).filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
        assertEquals(TOUTES, PerimetreRaisons.filiale(Filiale.TPOT).filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES),
                "TPOT (exploitation) voit toutes les raisons");
        assertEquals(List.of("Surchauffe"), PerimetreRaisons.filiale(Filiale.ANEO).filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
        assertEquals(List.of(), PerimetreRaisons.filiale(Filiale.TDC).filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
        assertEquals(List.of(), PerimetreRaisons.AUCUNE.filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
    }

    @Test
    void lePerimetreCompletGardeToutDansLOrdre() {
        assertEquals(List.of("Surchauffe", "Batterie faible", "Écran éteint", "Débit faible"),
                PerimetreRaisons.TOUT.filtrer(StatutPorteur.DEGRADE, TOUTES, ALERTES));
    }

    @Test
    void laRaisonHorsLigneNeConcerneQueAerolink() {
        var horsLigne = List.of("Aucun signal depuis plus de 30 s");
        assertEquals(horsLigne, PerimetreRaisons.filiale(Filiale.AEROLINK).filtrer(StatutPorteur.HORS_LIGNE, horsLigne, ALERTES));
        assertEquals(List.of(), PerimetreRaisons.filiale(Filiale.TPUB).filtrer(StatutPorteur.HORS_LIGNE, horsLigne, ALERTES));
        assertEquals(List.of(), PerimetreRaisons.filiale(Filiale.SPH_AIR).filtrer(StatutPorteur.HORS_LIGNE, horsLigne, ALERTES));
    }
}
