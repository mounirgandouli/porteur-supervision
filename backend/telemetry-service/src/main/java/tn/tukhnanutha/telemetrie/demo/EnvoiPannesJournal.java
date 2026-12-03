package tn.tukhnanutha.telemetrie.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Remplace MQTT quand mqtt.enabled=false : la commande est seulement journalisée. */
@Component
@ConditionalOnProperty(prefix = "mqtt", name = "enabled", havingValue = "false")
public class EnvoiPannesJournal implements EnvoiPannes {

    private static final Logger log = LoggerFactory.getLogger(EnvoiPannesJournal.class);

    @Override
    public void envoyer(CommandePanne commande) {
        log.info("MQTT désactivé, panne {} de {} non envoyée", commande.panne(), commande.porteurCode());
    }
}
