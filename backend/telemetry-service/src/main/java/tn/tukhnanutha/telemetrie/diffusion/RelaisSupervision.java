package tn.tukhnanutha.telemetrie.diffusion;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Diffuse mesures et changements de statut seulement après le commit en base. */
@Component
public class RelaisSupervision {

    private final PublicateurSupervision publicateur;

    public RelaisSupervision(PublicateurSupervision publicateur) {
        this.publicateur = publicateur;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void relayerMesure(MesureDiffusee mesure) {
        publicateur.publierMesure(mesure);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void relayerStatut(ChangementStatut changement) {
        publicateur.publierStatut(changement);
    }
}
