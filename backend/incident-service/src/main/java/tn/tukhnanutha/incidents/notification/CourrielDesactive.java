package tn.tukhnanutha.incidents.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** E-mails désactivés (incidents.courriel.actif=false) : l'envoi est seulement journalisé, sans le contenu. */
@Component
@ConditionalOnProperty(prefix = "incidents.courriel", name = "actif", havingValue = "false")
public class CourrielDesactive implements EnvoiCourriel {

    private static final Logger log = LoggerFactory.getLogger(CourrielDesactive.class);

    @Override
    public void envoyer(String adresse, String sujet, String corps) {
        log.info("E-mails désactivés : « {} » non envoyé", sujet);
    }
}
