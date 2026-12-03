package tn.tukhnanutha.incidents.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tn.tukhnanutha.incidents.dto.Demandes.MessageIncident;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.securite.VisibiliteIncidents;

import java.util.function.Predicate;

/**
 * Après le commit : chaque création ou changement d'incident part sur le WebSocket de chaque utilisateur connecté qui
 * a le droit de le voir (/user/queue/incidents), dans la version restreinte à son périmètre. Pas de diffusion générale.
 */
@Component
public class DiffusionIncidents {

    /** Côté navigateur : abonnement à /user/queue/incidents. */
    public static final String DESTINATION = "/queue/incidents";

    private static final Logger log = LoggerFactory.getLogger(DiffusionIncidents.class);

    private final SimpMessagingTemplate stomp;
    private final SimpUserRegistry connectes;
    private final VisibiliteIncidents visibilite;

    public DiffusionIncidents(SimpMessagingTemplate stomp, SimpUserRegistry connectes, VisibiliteIncidents visibilite) {
        this.stomp = stomp;
        this.connectes = connectes;
        this.visibilite = visibilite;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void diffuser(RelaisIncidents.IncidentModifie evenement) {
        envoyer(evenement.incident(), "INCIDENT", null, null);
    }

    /** Notification d'escalade : seulement aux utilisateurs connectés qui en sont destinataires (rôle du palier). */
    public void notifier(Declenchement declenchement, String message) {
        envoyer(declenchement.incident(), declenchement.niveau().name(), message,
                a -> visibilite.estDestinataire(a, declenchement.niveau()));
    }

    /**
     * Envoie un message aux utilisateurs connectés qui voient l'incident ; si {@code destinataire} n'est pas null,
     * seulement à ceux qui le satisfont.
     */
    public void envoyer(IncidentDto incident, String type, String message, Predicate<Authentication> destinataire) {
        for (SimpUser utilisateur : connectes.getUsers()) {
            if (utilisateur.getPrincipal() instanceof Authentication authentification
                    && (destinataire == null || destinataire.test(authentification))) {
                ProjectionIncidents.projeter(incident, visibilite.perimetre(authentification)).ifPresent(vue -> {
                    try {
                        stomp.convertAndSendToUser(utilisateur.getName(), DESTINATION, new MessageIncident(type, vue, message));
                    } catch (MessagingException e) {
                        log.warn("Diffusion WebSocket de l'incident {} à {} impossible : {}", incident.numero(),
                                utilisateur.getName(), e.getMessage());
                    }
                });
            }
        }
    }
}
