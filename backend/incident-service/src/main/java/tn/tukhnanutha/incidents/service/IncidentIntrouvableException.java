package tn.tukhnanutha.incidents.service;

/** Incident inexistant, ou hors du périmètre de l'utilisateur (HTTP 404 dans les deux cas). */
public class IncidentIntrouvableException extends RuntimeException {

    public IncidentIntrouvableException(Long id) {
        super("Incident introuvable : " + id);
    }
}
