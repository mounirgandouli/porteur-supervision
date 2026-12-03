package tn.tukhnanutha.telemetrie.domaine;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EvaluateurStatutTest {

    private static final Instant T0 = Instant.parse("2026-10-29T12:00:00Z");

    private final EvaluateurStatut evaluateur = new EvaluateurStatut();

    private static AlerteActive alerte(long id, String metrique, Severite severite, String message, int minute) {
        return new AlerteActive(id, "TN-SOU-001", metrique, severite, message, T0.plusSeconds(60L * minute));
    }

    @Test
    void sansAlerteLePorteurEstEnService() {
        var e = evaluateur.evaluer(List.of(), false);
        assertEquals(StatutPorteur.EN_SERVICE, e.statut());
        assertTrue(e.raisons().isEmpty());
    }

    @Test
    void uneAlerteMajeureOuCritiqueRendLePorteurDegrade() {
        assertEquals(StatutPorteur.DEGRADE, evaluateur.evaluer(
                List.of(alerte(1, "ECRAN_ACTIF", Severite.MAJEURE, "Écran éteint", 0)), false).statut());
        assertEquals(StatutPorteur.DEGRADE, evaluateur.evaluer(
                List.of(alerte(2, "BATTERIE_PCT", Severite.CRITIQUE, "Batterie critique", 0)), false).statut());
    }

    @Test
    void uneAlerteMineureSeuleLaisseEnServiceMaisDonneUneRaison() {
        var e = evaluateur.evaluer(List.of(alerte(1, "DEBIT_MBPS", Severite.MINEURE, "Débit faible", 0)), false);
        assertEquals(StatutPorteur.EN_SERVICE, e.statut());
        assertEquals(List.of("Débit faible"), e.raisons());
    }

    @Test
    void lAlerteHorsLigneEstIgnoree() {
        var e = evaluateur.evaluer(List.of(alerte(1, "HORS_LIGNE", Severite.CRITIQUE, "Porteur hors ligne", 0)), false);
        assertEquals(StatutPorteur.EN_SERVICE, e.statut());
        assertTrue(e.raisons().isEmpty());
    }

    @Test
    void unPorteurEnMaintenanceNEstJamaisDegrade() {
        var e = evaluateur.evaluer(List.of(alerte(1, "BATTERIE_PCT", Severite.CRITIQUE, "Batterie critique", 0)), true);
        assertEquals(StatutPorteur.EN_SERVICE, e.statut());
    }

    @Test
    void lesRaisonsSontTrieesDeLaPlusGraveALaPlusAncienne() {
        var e = evaluateur.evaluer(List.of(
                alerte(1, "DEBIT_MBPS", Severite.MINEURE, "Débit faible", 0),
                alerte(2, "BATTERIE_PCT", Severite.MAJEURE, "Batterie faible", 5),
                alerte(3, "ECRAN_ACTIF", Severite.MAJEURE, "Écran éteint", 2),
                alerte(4, "BATTERIE_PCT", Severite.CRITIQUE, "Batterie critique", 6)), false);
        assertEquals(List.of("Batterie critique", "Écran éteint", "Batterie faible", "Débit faible"), e.raisons());
    }

    @Test
    void unPorteurSilencieuxEstHorsLigne() {
        Duration delai = Duration.ofSeconds(30);
        assertTrue(evaluateur.estHorsLigne(T0.minusSeconds(31), T0, delai));
        assertFalse(evaluateur.estHorsLigne(T0.minusSeconds(10), T0, delai));
        assertTrue(evaluateur.estHorsLigne(null, T0, delai));
    }
}
