package tn.tukhnanutha.telemetrie.demo;

/** Panne impossible sur ce Porteur (ex. panne d'écran sur un type D). */
public class DemandeRefuseeException extends RuntimeException {

    public DemandeRefuseeException(String message) {
        super(message);
    }
}
