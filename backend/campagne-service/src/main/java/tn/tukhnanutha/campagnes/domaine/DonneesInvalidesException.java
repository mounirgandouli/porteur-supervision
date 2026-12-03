package tn.tukhnanutha.campagnes.domaine;

/** Donnee de campagne, d annonceur ou de visuel invalide (HTTP 400). */
public class DonneesInvalidesException extends RuntimeException {

    public DonneesInvalidesException(String message) {
        super(message);
    }
}
