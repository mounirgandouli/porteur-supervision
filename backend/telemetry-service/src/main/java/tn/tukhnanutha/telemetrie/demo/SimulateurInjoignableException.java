package tn.tukhnanutha.telemetrie.demo;

/** Le broker MQTT n'accepte pas la commande de panne ; le détail technique reste dans les journaux. */
public class SimulateurInjoignableException extends RuntimeException {

    public SimulateurInjoignableException(Throwable cause) {
        super("Commande de panne non transmise", cause);
    }
}
