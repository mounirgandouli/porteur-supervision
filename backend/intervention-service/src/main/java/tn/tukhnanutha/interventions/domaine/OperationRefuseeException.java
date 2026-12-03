package tn.tukhnanutha.interventions.domaine;

/** Action impossible dans l'état actuel de l'intervention ou du Porteur (HTTP 409). */
public class OperationRefuseeException extends RuntimeException {

    public OperationRefuseeException(String message) {
        super(message);
    }
}
