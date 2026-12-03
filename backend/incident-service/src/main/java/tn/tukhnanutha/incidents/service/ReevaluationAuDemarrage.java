package tn.tukhnanutha.incidents.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Au démarrage, réévalue la proposition de résolution des incidents actifs (alertes résolues pendant un arrêt, règle modifiée). */
@Component
public class ReevaluationAuDemarrage {

    private static final Logger log = LoggerFactory.getLogger(ReevaluationAuDemarrage.class);

    private final IncidentService service;

    public ReevaluationAuDemarrage(IncidentService service) {
        this.service = service;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void reevaluer() {
        try {
            int n = service.reevaluerPropositions();
            if (n > 0) {
                log.info("{} incident(s) actif(s) dont la résolution est désormais proposée", n);
            }
        } catch (RuntimeException e) {
            log.warn("Réévaluation des propositions de résolution impossible : {}", e.getMessage());
        }
    }
}
