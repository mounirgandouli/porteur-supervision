package tn.tukhnanutha.commandes.mqtt;

/** Transmission d'une commande au Porteur (MQTT en production, faux en mémoire dans les tests). */
public interface EnvoiCommandes {

    /** @throws IllegalStateException si le broker est injoignable */
    void envoyer(String porteurCode, MessageCommande message);
}
