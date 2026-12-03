package tn.tukhnanutha.parc.service;

public class PorteurIntrouvableException extends RuntimeException {

    public PorteurIntrouvableException(String code) {
        super("Porteur introuvable : " + code);
    }
}
