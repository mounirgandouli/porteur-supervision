package tn.tukhnanutha.commandes.service;

public class CommandeIntrouvableException extends RuntimeException {

    public CommandeIntrouvableException(Long id) {
        super("Commande introuvable : " + id);
    }
}
