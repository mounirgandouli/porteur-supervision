package tn.tukhnanutha.telemetrie.parc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Remplace Kafka quand parc.kafka.enabled=false : l'événement est seulement journalisé. */
@Component
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "false")
public class PublicateurConnexionsJournal implements PublicateurConnexions {

    private static final Logger log = LoggerFactory.getLogger(PublicateurConnexionsJournal.class);

    @Override
    public void publier(EvenementParc evenement) {
        log.info("Kafka désactivé, {} de {} non diffusé", evenement.type(), evenement.porteurCode());
    }
}
