package tn.tukhnanutha.interventions.service;

/** Intervention inexistante, ou hors du périmètre de l'utilisateur (même réponse : 404, rien ne fuite). */
public class InterventionIntrouvableException extends RuntimeException {

    public InterventionIntrouvableException(Long id) {
        super("Intervention introuvable : " + id);
    }
}
