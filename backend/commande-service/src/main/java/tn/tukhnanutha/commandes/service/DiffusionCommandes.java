package tn.tukhnanutha.commandes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.commandes.dto.CommandeDto;
import tn.tukhnanutha.commandes.kafka.PublicateurCommandes;

/**
 * Chaque changement de statut (après validation en base) part sur le topic Kafka « commandes » et sur le
 * WebSocket /topic/commandes. Tous les rôles peuvent consulter l'historique : pas de filtrage par utilisateur.
 */
@Component
public class DiffusionCommandes {

    /** Côté navigateur : abonnement à /topic/commandes sur /ws/commandes. */
    public static final String DESTINATION = "/topic/commandes";

    private static final Logger log = LoggerFactory.getLogger(DiffusionCommandes.class);

    private final SimpMessagingTemplate stomp;
    private final PublicateurCommandes kafka;

    public DiffusionCommandes(SimpMessagingTemplate stomp, PublicateurCommandes kafka) {
        this.stomp = stomp;
        this.kafka = kafka;
    }

    public void diffuser(CommandeDto commande) {
        try {
            stomp.convertAndSend(DESTINATION, commande);
        } catch (MessagingException e) {
            log.warn("Diffusion WebSocket de la commande {} impossible : {}", commande.id(), e.getMessage());
        }
        kafka.publier(commande);
    }
}
