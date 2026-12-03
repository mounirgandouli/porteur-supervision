package tn.tukhnanutha.interventions.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tn.tukhnanutha.interventions.dto.InterventionDto;
import tn.tukhnanutha.interventions.kafka.PublicateurInterventions;

/**
 * Le service lève un événement Spring pendant sa transaction ; il ne part sur Kafka qu'après le commit,
 * pour ne jamais annoncer (et faire réparer un Porteur sur) une modification annulée.
 */
@Component
public class RelaisInterventions {

    /** Événement levé à chaque création ou changement d'intervention. */
    public record InterventionModifiee(InterventionDto intervention) {
    }

    private final PublicateurInterventions publicateur;

    public RelaisInterventions(PublicateurInterventions publicateur) {
        this.publicateur = publicateur;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void relayer(InterventionModifiee evenement) {
        publicateur.publier(evenement.intervention());
    }
}
