package tn.tukhnanutha.telemetrie.demo;

/** Transmet une commande de panne au simulateur. */
public interface EnvoiPannes {

    /** @throws SimulateurInjoignableException si le broker MQTT est injoignable */
    void envoyer(CommandePanne commande);
}
