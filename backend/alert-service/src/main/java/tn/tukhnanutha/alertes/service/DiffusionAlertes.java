package tn.tukhnanutha.alertes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tn.tukhnanutha.alertes.dto.EvenementAlerte;
import tn.tukhnanutha.alertes.kafka.PublicateurAlertes;
import tn.tukhnanutha.alertes.securite.VisibiliteAlertes;

/**
 * Après le commit : chaque création ou changement part sur le topic Kafka « alertes », et sur le WebSocket
 * de chaque utilisateur connecté qui a le droit de la voir (/user/queue/alertes). Pas de diffusion générale :
 * un responsable de filiale ne doit pas recevoir les alertes des autres filiales.
 */
@Component
public class DiffusionAlertes {

    /** Côté navigateur : abonnement à /user/queue/alertes. */
    public static final String DESTINATION = "/queue/alertes";

    private static final Logger log = LoggerFactory.getLogger(DiffusionAlertes.class);

    private final SimpMessagingTemplate stomp;
    private final SimpUserRegistry connectes;
    private final VisibiliteAlertes visibilite;
    private final PublicateurAlertes kafka;

    public DiffusionAlertes(SimpMessagingTemplate stomp, SimpUserRegistry connectes, VisibiliteAlertes visibilite,
                            PublicateurAlertes kafka) {
        this.stomp = stomp;
        this.connectes = connectes;
        this.visibilite = visibilite;
        this.kafka = kafka;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void diffuser(EvenementAlerte evenement) {
        for (SimpUser utilisateur : connectes.getUsers()) {
            if (utilisateur.getPrincipal() instanceof Authentication authentification
                    && visibilite.perimetre(authentification).inclut(evenement.alerte().metrique())) {
                try {
                    stomp.convertAndSendToUser(utilisateur.getName(), DESTINATION, evenement);
                } catch (MessagingException e) {
                    log.warn("Diffusion WebSocket de l'alerte {} à {} impossible : {}", evenement.alerte().id(),
                            utilisateur.getName(), e.getMessage());
                }
            }
        }
        // Toutes les transitions : le service Télémétrie doit savoir quand une alerte se ferme.
        kafka.publier(evenement);
    }
}
