package tn.tukhnanutha.interventions.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.interventions.dto.InterventionDto;

/** Kafka désactivé (interventions.kafka.enabled=false) : les changements sont seulement journalisés. */
@Component
@ConditionalOnProperty(prefix = "interventions.kafka", name = "enabled", havingValue = "false")
public class PublicateurInterventionsJournal implements PublicateurInterventions {

    private static final Logger log = LoggerFactory.getLogger(PublicateurInterventionsJournal.class);

    @Override
    public void publier(InterventionDto intervention) {
        log.debug("Kafka désactivé : intervention {} {} non publiée", intervention.id(), intervention.statut());
    }
}
