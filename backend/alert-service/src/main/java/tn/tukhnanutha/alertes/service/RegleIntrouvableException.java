package tn.tukhnanutha.alertes.service;

public class RegleIntrouvableException extends RuntimeException {

    public RegleIntrouvableException(Long id) {
        super("Règle introuvable : " + id);
    }
}
