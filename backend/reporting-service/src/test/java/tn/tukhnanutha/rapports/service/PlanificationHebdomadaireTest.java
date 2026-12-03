package tn.tukhnanutha.rapports.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * La planification réelle (désactivée dans les autres tests) démarre : cron et délais de @Scheduled valides
 * (un délai « 10m » au lieu de « PT10M » empêchait le service de démarrer).
 */
@SpringBootTest(properties = {"rapports.hebdomadaires.auto=true", "rapports.hebdomadaires.delai-rattrapage=PT1H"})
class PlanificationHebdomadaireTest {

    @Autowired PlanificationHebdomadaire planification;

    @Test
    void laPlanificationDemarreAvecLaConfigurationDuService() {
        assertNotNull(planification);
    }
}
