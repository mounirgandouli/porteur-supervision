package tn.tukhnanutha.commandes.domaine;

/** Commande impossible dans l'état actuel du Porteur (HTTP 409). */
public class OperationRefuseeException extends RuntimeException {

    public OperationRefuseeException(String message) {
        super(message);
    }
}
