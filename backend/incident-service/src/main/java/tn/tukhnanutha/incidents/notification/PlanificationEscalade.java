package tn.tukhnanutha.incidents.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Lance périodiquement une passe d'escalade (toutes les 30 s par défaut) ; ne laisse jamais une exception sortir. */
@Component
public class PlanificationEscalade {

    private static final Logger log = LoggerFactory.getLogger(PlanificationEscalade.class);

    private final ServiceEscalade escalade;

    public PlanificationEscalade(ServiceEscalade escalade) {
        this.escalade = escalade;
    }

    @Scheduled(initialDelayString = "${incidents.periode-escalade-ms:30000}", fixedDelayString = "${incidents.periode-escalade-ms:30000}")
    public void passer() {
        try {
            escalade.executer();
        } catch (RuntimeException e) {
            log.error("Passe d'escalade impossible ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }
}
