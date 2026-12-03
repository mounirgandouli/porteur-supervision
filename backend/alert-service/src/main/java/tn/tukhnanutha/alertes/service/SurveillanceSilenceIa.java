package tn.tukhnanutha.alertes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vérifie périodiquement que l'IA fournit encore des prédictions pour les alertes préventives ouvertes. */
@Component
public class SurveillanceSilenceIa {

    private static final Logger log = LoggerFactory.getLogger(SurveillanceSilenceIa.class);
    private final AlerteService alertes;

    public SurveillanceSilenceIa(AlerteService alertes) {
        this.alertes = alertes;
    }

    @Scheduled(fixedDelayString = "${ia.silence-verification-ms:${IA_SILENCE_VERIFICATION_MS:30000}}",
            initialDelayString = "${ia.silence-verification-ms:${IA_SILENCE_VERIFICATION_MS:30000}}")
    public void verifier() {
        try {
            alertes.verifierSilenceIa();
        } catch (RuntimeException e) {
            log.warn("Vérification du silence de l'IA impossible : {}", e.getMessage());
        }
    }
}
