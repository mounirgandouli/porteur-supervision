package tn.tukhnanutha.commandes.domaine;

/** Paramètres absents ou incorrects pour le type de commande (HTTP 400). */
public class ParametresInvalidesException extends RuntimeException {

    public ParametresInvalidesException(String message) {
        super(message);
    }
}
