package tn.tukhnanutha.alertes.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tn.tukhnanutha.alertes.domaine.ReglePreventive;
import tn.tukhnanutha.alertes.domaine.ReglePreventive.Decision;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Les seuils de l'alerte préventive viennent des variables d'environnement IA_SEUIL_RISQUE et IA_SEUIL_AUTONOMIE_H. */
@SpringBootTest(properties = {"IA_SEUIL_RISQUE=55", "IA_SEUIL_AUTONOMIE_H=7"})
@Import(ConfigTestAlertes.class)
class SeuilsPreventifsConfigurablesTest {

    @Autowired ReglePreventive regle;

    @Test
    void laReglePreventiveLitLesVariablesPartageesAvecIaService() {
        assertEquals(55, regle.seuilRisque());
        assertEquals(7.0, regle.seuilAutonomieH());
        assertEquals(Decision.DECLENCHEE, regle.evaluer(6.9, 0));
        assertEquals(Decision.DECLENCHEE, regle.evaluer(24.0, 56));
        assertEquals(Decision.INCHANGEE, regle.evaluer(24.0, 55));
    }
}
