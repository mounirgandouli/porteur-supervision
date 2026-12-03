package tn.tukhnanutha.utilisateurs.service;

public class UtilisateurIntrouvableException extends RuntimeException {

    public UtilisateurIntrouvableException(String id) {
        super("Utilisateur introuvable : " + id);
    }
}
