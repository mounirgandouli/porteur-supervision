package tn.tukhnanutha.campagnes.domaine;

/** Action impossible dans l etat actuel (HTTP 409). */
public class OperationRefuseeException extends RuntimeException {

    public OperationRefuseeException(String message) {
        super(message);
    }
}
