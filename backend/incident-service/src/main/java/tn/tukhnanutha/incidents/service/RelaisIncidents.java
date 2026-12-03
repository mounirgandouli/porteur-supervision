package tn.tukhnanutha.incidents.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.kafka.PublicateurIncidents;

/** L'événement est levé pendant la transaction ; l'incident ne part sur Kafka qu'après le commit. */
@Component
public class RelaisIncidents {

    /** Événement levé à chaque création ou changement d'incident. */
    public record IncidentModifie(IncidentDto incident) {
    }

    private final PublicateurIncidents publicateur;

    public RelaisIncidents(PublicateurIncidents publicateur) {
        this.publicateur = publicateur;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void relayer(IncidentModifie evenement) {
        publicateur.publier(evenement.incident());
    }
}
