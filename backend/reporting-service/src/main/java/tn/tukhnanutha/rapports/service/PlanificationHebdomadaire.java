package tn.tukhnanutha.rapports.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Déclenche les rapports hebdomadaires : lundi 6 h (fuseau des rapports), et un rattrapage régulier pour une
 * semaine manquée (service arrêté le lundi). Le premier rattrapage attend la relecture de Kafka au démarrage.
 * Désactivé par rapports.hebdomadaires.auto=false (tests).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "rapports.hebdomadaires.auto", havingValue = "true", matchIfMissing = true)
public class PlanificationHebdomadaire {

    private static final Logger LOG = LoggerFactory.getLogger(PlanificationHebdomadaire.class);

    private final RapportsHebdomadaires rapports;

    public PlanificationHebdomadaire(RapportsHebdomadaires rapports) {
        this.rapports = rapports;
    }

    @Scheduled(cron = "0 0 6 * * MON", zone = "${rapports.fuseau}")
    public void chaqueLundi() {
        executer();
    }

    @Scheduled(initialDelayString = "${rapports.hebdomadaires.delai-rattrapage:PT10M}", fixedDelayString = "PT1H")
    public void rattrapage() {
        executer();
    }

    private void executer() {
        try {
            rapports.genererManquants();
        } catch (RuntimeException e) {
            LOG.warn("Rapports hebdomadaires non générés : {}", e.getMessage(), e);
        }
    }
}
