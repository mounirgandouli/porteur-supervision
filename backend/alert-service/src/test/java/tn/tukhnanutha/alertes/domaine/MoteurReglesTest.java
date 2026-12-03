package tn.tukhnanutha.alertes.domaine;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static tn.tukhnanutha.alertes.domaine.MoteurRegles.Resultat.DECLENCHEE;
import static tn.tukhnanutha.alertes.domaine.MoteurRegles.Resultat.NON_APPLICABLE;
import static tn.tukhnanutha.alertes.domaine.MoteurRegles.Resultat.NORMALE;

class MoteurReglesTest {

    private final MoteurRegles moteur = new MoteurRegles();

    private final RegleAlerte batterieFaible =
            new RegleAlerte("Batterie faible", Metrique.BATTERIE_PCT, Operateur.INFERIEUR, 20, Severite.MAJEURE, true);
    private final RegleAlerte ecranEteint =
            new RegleAlerte("Écran éteint", Metrique.ECRAN_ACTIF, Operateur.EGAL, 0, Severite.MAJEURE, true);
    private final RegleAlerte horsLigne =
            new RegleAlerte("Porteur hors ligne", Metrique.HORS_LIGNE, Operateur.EGAL, 1, Severite.CRITIQUE, true);

    private static Map<Metrique, Double> mesure(boolean avecEcran, double batterie, boolean ecranActif) {
        return MoteurRegles.valeursMesure(avecEcran, batterie, 60, 150, 24, 12, ecranActif);
    }

    @Test
    void uneBatterieSousLeSeuilDeclencheLaRegle() {
        assertEquals(DECLENCHEE, moteur.evaluer(batterieFaible, mesure(true, 19.9, true)));
    }

    @Test
    void leSeuilLuiMemeNeDeclenchePasUnInferieurStrict() {
        assertEquals(NORMALE, moteur.evaluer(batterieFaible, mesure(true, 20, true)));
        assertEquals(NORMALE, moteur.evaluer(batterieFaible, mesure(true, 85, true)));
    }

    @Test
    void uneRegleInactiveNEstJamaisAppliquee() {
        var inactive = new RegleAlerte("Batterie faible", Metrique.BATTERIE_PCT, Operateur.INFERIEUR, 20,
                Severite.MAJEURE, false);
        assertEquals(NON_APPLICABLE, moteur.evaluer(inactive, mesure(true, 5, true)));
    }

    @Test
    void lEcranEteintNeConcernePasUnPorteurSansEcran() {
        assertEquals(DECLENCHEE, moteur.evaluer(ecranEteint, mesure(true, 80, false)));
        assertEquals(NORMALE, moteur.evaluer(ecranEteint, mesure(true, 80, true)));
        assertEquals(NON_APPLICABLE, moteur.evaluer(ecranEteint, mesure(false, 80, false)), "type D");
    }

    @Test
    void lesReglesDeStatutNeSontPasEvalueesSurUneMesureEtInversement() {
        assertEquals(NON_APPLICABLE, moteur.evaluer(horsLigne, mesure(true, 80, true)));
        assertEquals(NON_APPLICABLE, moteur.evaluer(batterieFaible, MoteurRegles.valeursStatut(true)));
        assertEquals(DECLENCHEE, moteur.evaluer(horsLigne, MoteurRegles.valeursStatut(true)));
        assertEquals(NORMALE, moteur.evaluer(horsLigne, MoteurRegles.valeursStatut(false)));
    }

    @Test
    void chaqueOperateurCompareCorrectement() {
        assertTrue(Operateur.INFERIEUR.estVerifie(1, 2));
        assertFalse(Operateur.INFERIEUR.estVerifie(2, 2));
        assertTrue(Operateur.INFERIEUR_OU_EGAL.estVerifie(2, 2));
        assertTrue(Operateur.SUPERIEUR.estVerifie(3, 2));
        assertFalse(Operateur.SUPERIEUR.estVerifie(2, 2));
        assertTrue(Operateur.SUPERIEUR_OU_EGAL.estVerifie(2, 2));
        assertTrue(Operateur.EGAL.estVerifie(0, 0));
        assertFalse(Operateur.EGAL.estVerifie(1, 0));
        assertTrue(Operateur.DIFFERENT.estVerifie(1, 0));
    }

    @Test
    void leMessageDonneLaValeurEtLeSeuil() {
        assertEquals("Batterie faible : 18,5 % (seuil < 20 %)", moteur.message(batterieFaible, 18.5));
        assertEquals("Batterie faible : 7 % (seuil < 20 %)", moteur.message(batterieFaible, 7));
        assertEquals("Écran éteint", moteur.message(ecranEteint, 0));
    }
}
