package tn.tukhnanutha.parc.evenement;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Le service lève des événements Spring pendant sa transaction ; ils ne partent sur Kafka
 * qu'après le commit, pour ne jamais annoncer une modification annulée.
 */
@Component
public class RelaisEvenements {

    private final PublicateurEvenements publicateur;

    public RelaisEvenements(PublicateurEvenements publicateur) {
        this.publicateur = publicateur;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void relayer(EvenementParc evenement) {
        publicateur.publier(evenement);
    }
}
