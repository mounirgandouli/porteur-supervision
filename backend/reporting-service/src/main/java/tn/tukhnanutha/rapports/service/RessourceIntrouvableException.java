package tn.tukhnanutha.rapports.service;

/** Rapport demandé inexistant ou hors du périmètre de l'utilisateur (404, sans dire lequel des deux). */
public class RessourceIntrouvableException extends RuntimeException {

    public RessourceIntrouvableException(String message) {
        super(message);
    }
}
