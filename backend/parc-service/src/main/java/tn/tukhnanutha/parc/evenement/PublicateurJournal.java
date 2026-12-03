package tn.tukhnanutha.parc.evenement;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Remplace Kafka quand parc.kafka.enabled=false (tests, démarrage sans broker) : les événements sont seulement journalisés. */
@Component
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "false")
public class PublicateurJournal implements PublicateurEvenements {

    private static final Logger log = LoggerFactory.getLogger(PublicateurJournal.class);

    @Override
    public void publier(EvenementParc evenement) {
        log.info("Kafka désactivé, événement {} de {} non diffusé", evenement.type(), evenement.porteurCode());
    }
}
