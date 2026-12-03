package tn.tukhnanutha.alertes.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.dto.EvenementAlerte;

/** Remplace Kafka quand alertes.kafka.enabled=false : l'événement est seulement journalisé. */
@Component
@ConditionalOnProperty(prefix = "alertes.kafka", name = "enabled", havingValue = "false")
public class PublicateurAlertesJournal implements PublicateurAlertes {

    private static final Logger log = LoggerFactory.getLogger(PublicateurAlertesJournal.class);

    @Override
    public void publier(EvenementAlerte evenement) {
        log.info("Kafka désactivé, alerte {} ({}) non diffusée", evenement.alerte().id(), evenement.type());
    }
}
