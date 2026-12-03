package tn.tukhnanutha.commandes.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.commandes.dto.CommandeDto;

/** Kafka désactivé (commandes.kafka.enabled=false) : les changements sont seulement journalisés. */
@Component
@ConditionalOnProperty(prefix = "commandes.kafka", name = "enabled", havingValue = "false")
public class PublicateurCommandesJournal implements PublicateurCommandes {

    private static final Logger log = LoggerFactory.getLogger(PublicateurCommandesJournal.class);

    @Override
    public void publier(CommandeDto commande) {
        log.debug("Kafka désactivé : commande {} {} non publiée", commande.id(), commande.statut());
    }
}
