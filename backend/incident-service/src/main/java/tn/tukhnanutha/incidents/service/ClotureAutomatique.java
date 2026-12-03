package tn.tukhnanutha.incidents.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Clôture périodiquement les incidents résolus dont la panne n'est pas revenue (idempotent). */
@Component
public class ClotureAutomatique {

    private static final Logger log = LoggerFactory.getLogger(ClotureAutomatique.class);

    private final IncidentService service;

    public ClotureAutomatique(IncidentService service) {
        this.service = service;
    }

    @Scheduled(initialDelayString = "${incidents.periode-cloture-ms:60000}", fixedDelayString = "${incidents.periode-cloture-ms:60000}")
    public void cloturer() {
        try {
            int n = service.cloturerEchus();
            if (n > 0) {
                log.info("{} incident(s) clôturé(s) automatiquement", n);
            }
        } catch (RuntimeException e) {
            log.error("Clôture automatique impossible : {}", e.getMessage());
        }
    }
}
