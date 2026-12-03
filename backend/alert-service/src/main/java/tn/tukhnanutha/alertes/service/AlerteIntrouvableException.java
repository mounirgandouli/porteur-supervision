package tn.tukhnanutha.alertes.service;

public class AlerteIntrouvableException extends RuntimeException {

    public AlerteIntrouvableException(Long id) {
        super("Alerte introuvable : " + id);
    }
}
