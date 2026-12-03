package tn.tukhnanutha.alertes.domaine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tn.tukhnanutha.alertes.domaine.ReglePreventive.Decision.DECLENCHEE;
import static tn.tukhnanutha.alertes.domaine.ReglePreventive.Decision.INCHANGEE;
import static tn.tukhnanutha.alertes.domaine.ReglePreventive.Decision.NORMALE;

class ReglePreventiveTest {

    private final ReglePreventive regle = ReglePreventive.parDefaut();

    @Test
    void sousTroisHeuresOuAuDelaDe70() {
        assertEquals(DECLENCHEE, regle.evaluer(2.9, 10));
        assertEquals(DECLENCHEE, regle.evaluer(20.0, 71));
        assertEquals(INCHANGEE, regle.evaluer(3.0, 70), "pile sur les seuils : pas d'alerte");
    }

    @Test
    void retourALaNormaleAvecUneMarge() {
        assertEquals(INCHANGEE, regle.evaluer(3.5, 20), "entre 3 et 4 h : on ne résout pas encore");
        assertEquals(INCHANGEE, regle.evaluer(10.0, 65));
        assertEquals(NORMALE, regle.evaluer(4.0, 60));
        assertEquals(NORMALE, regle.evaluer(null, 0));
    }

    @Test
    void lesSeuilsSontConfigurables() {
        ReglePreventive stricte = new ReglePreventive(6, 50);
        assertEquals(DECLENCHEE, stricte.evaluer(5.9, 0));
        assertEquals(DECLENCHEE, stricte.evaluer(24.0, 51));
        assertEquals(INCHANGEE, stricte.evaluer(6.0, 50));
        assertEquals(NORMALE, stricte.evaluer(7.0, 40), "marge de retour : seuil + 1 h, seuil - 10");
        assertThrows(IllegalArgumentException.class, () -> new ReglePreventive(0, 70));
        assertThrows(IllegalArgumentException.class, () -> new ReglePreventive(3, 101));
    }

    @Test
    void metriqueEtMessage() {
        assertEquals(Metrique.ECRAN_ACTIF, ReglePreventive.metrique("ECRAN_ACTIF"));
        assertEquals(Metrique.BATTERIE_PCT, ReglePreventive.metrique(null));
        assertEquals(Metrique.BATTERIE_PCT, ReglePreventive.metrique("INCONNUE"));
        assertEquals("Autonomie prévue 2,4 h, risque 35/100 : charge en baisse",
                regle.message(2.4, 35, "charge en baisse"));
        assertEquals("Risque de panne 82/100", regle.message(10.0, 82, null));
        assertTrue(regle.message(1.0, 1, "x".repeat(400)).length() <= 300);
    }
}
