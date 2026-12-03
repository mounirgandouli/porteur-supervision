package tn.tukhnanutha.rapports.service;

/** Période ou filtres incorrects (HTTP 400). */
public class ParametresInvalidesException extends RuntimeException {

    public ParametresInvalidesException(String message) {
        super(message);
    }
}
