package tn.tukhnanutha.parc.domaine;

/** Opération interdite par les règles du parc (ex. modifier un Porteur retiré). */
public class OperationRefuseeException extends RuntimeException {

    public OperationRefuseeException(String message) {
        super(message);
    }
}
