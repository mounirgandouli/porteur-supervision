package tn.tukhnanutha.incidents.domaine;

/** Action impossible dans l'état actuel de l'incident (HTTP 409). */
public class OperationRefuseeException extends RuntimeException {

    public OperationRefuseeException(String message) {
        super(message);
    }
}
