package tn.tukhnanutha.utilisateurs.domaine;

/** Opération interdite : identifiant déjà pris, se désactiver soi-même, rôle et filiale incohérents… */
public class OperationRefuseeException extends RuntimeException {

    public OperationRefuseeException(String message) {
        super(message);
    }
}
