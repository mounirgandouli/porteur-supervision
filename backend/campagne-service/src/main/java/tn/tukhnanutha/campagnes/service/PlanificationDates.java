package tn.tukhnanutha.campagnes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Fait passer les campagnes de PLANIFIEE à EN_COURS puis TERMINEE à la date réelle (chaque minute). */
@Component
public class PlanificationDates {

    private static final Logger JOURNAL = LoggerFactory.getLogger(PlanificationDates.class);
    private final CampagneService service;

    public PlanificationDates(CampagneService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${campagnes.periode-dates-ms:60000}", initialDelay = 5000)
    public void synchroniser() {
        try {
            int n = service.synchroniserDates();
            if (n > 0) {
                JOURNAL.info("{} campagne(s) ont changé de statut selon la date", n);
            }
        } catch (RuntimeException e) {
            JOURNAL.warn("Passage des campagnes selon la date impossible : {}", e.toString());
        }
    }
}
