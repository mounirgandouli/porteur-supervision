package tn.tukhnanutha.alertes.domaine;

/** Transition interdite par le cycle de vie d'une alerte (ex. acquitter une alerte résolue). */
public class OperationRefuseeException extends RuntimeException {

    public OperationRefuseeException(String message) {
        super(message);
    }
}
