package tn.tukhnanutha.telemetrie.parc;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Publie la PREMIERE_CONNEXION seulement après le commit de la mesure. */
@Component
public class RelaisConnexions {

    private final PublicateurConnexions publicateur;

    public RelaisConnexions(PublicateurConnexions publicateur) {
        this.publicateur = publicateur;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void relayer(EvenementParc evenement) {
        publicateur.publier(evenement);
    }
}
