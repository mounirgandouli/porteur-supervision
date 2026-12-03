package tn.tukhnanutha.rapports.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tn.tukhnanutha.rapports.service.ParametresInvalidesException;
import tn.tukhnanutha.rapports.service.RessourceIntrouvableException;

/** Erreurs renvoyées au format ProblemDetail (RFC 9457) ; le frontend affiche le champ « detail ». */
@RestControllerAdvice
public class GestionErreurs {

    @ExceptionHandler(ParametresInvalidesException.class)
    public ProblemDetail parametres(ParametresInvalidesException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(RessourceIntrouvableException.class)
    public ProblemDetail introuvable(RessourceIntrouvableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ProblemDetail illisible(Exception e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Requête illisible : période AUJOURDHUI, SEPT_JOURS, TRENTE_JOURS ou PERSONNALISEE, dates AAAA-MM-JJ");
    }
}
