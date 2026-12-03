package tn.tukhnanutha.incidents.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.incidents.dto.IncidentDto;

/** Kafka désactivé (incidents.kafka.enabled=false) : les changements sont seulement journalisés. */
@Component
@ConditionalOnProperty(prefix = "incidents.kafka", name = "enabled", havingValue = "false")
public class PublicateurIncidentsJournal implements PublicateurIncidents {

    private static final Logger log = LoggerFactory.getLogger(PublicateurIncidentsJournal.class);

    @Override
    public void publier(IncidentDto incident) {
        log.debug("Kafka désactivé : incident {} {} non publié", incident.numero(), incident.statut());
    }
}
