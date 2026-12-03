package tn.tukhnanutha.utilisateurs.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import tn.tukhnanutha.utilisateurs.annuaire.VerificationDroits;
import tn.tukhnanutha.utilisateurs.domaine.OperationRefuseeException;
import tn.tukhnanutha.utilisateurs.service.UtilisateurIntrouvableException;

import java.util.stream.Collectors;

/** Erreurs au format ProblemDetail ; le frontend affiche le champ « detail ». */
@RestControllerAdvice
public class GestionErreurs {

    private static final Logger log = LoggerFactory.getLogger(GestionErreurs.class);

    @ExceptionHandler(UtilisateurIntrouvableException.class)
    public ProblemDetail introuvable(UtilisateurIntrouvableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(OperationRefuseeException.class)
    public ProblemDetail refusee(OperationRefuseeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalide(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(erreur -> erreur.getDefaultMessage()).distinct().collect(Collectors.joining(" ; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Saisie invalide : " + detail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail illisible(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Requête illisible : vérifiez le rôle et la filiale");
    }

    /**
     * Keycloak a répondu 403 : le jeton du compte de service est valide mais sans les rôles realm-management. Ce n'est pas
     * une indisponibilité : on le dit, pour ne pas faire chercher une panne de réseau (cause réelle d'une migration de secrets).
     */
    @ExceptionHandler(HttpClientErrorException.Forbidden.class)
    public ProblemDetail droitsManquants(HttpClientErrorException.Forbidden e) {
        log.error("Keycloak refuse l'opération au compte de service gestion-utilisateurs (403) : il lui manque des rôles "
                + "realm-management. {}", VerificationDroits.REMEDE);
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "Keycloak a refusé l'opération : le compte de service de la gestion des utilisateurs n'a pas les droits "
                        + "requis. Contactez l'administrateur technique (voir docs/securite.md, « Diagnostic »).");
    }

    /** Keycloak injoignable ou réponse inattendue : 502, sans détailler la réponse de Keycloak. */
    @ExceptionHandler(RestClientException.class)
    public ProblemDetail keycloak(RestClientException e) {
        log.error("Appel à l'API d'administration de Keycloak en échec : {}", e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "Keycloak ne répond pas ou a refusé l'opération ; réessayez plus tard");
    }
}
