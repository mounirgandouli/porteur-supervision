package tn.tukhnanutha.alertes.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tn.tukhnanutha.alertes.domaine.OperationRefuseeException;
import tn.tukhnanutha.alertes.service.AlerteIntrouvableException;
import tn.tukhnanutha.alertes.service.RegleIntrouvableException;

import java.util.stream.Collectors;

/** Erreurs renvoyées au format ProblemDetail (RFC 9457) ; le frontend affiche le champ « detail ». */
@RestControllerAdvice
public class GestionErreurs {

    @ExceptionHandler({AlerteIntrouvableException.class, RegleIntrouvableException.class})
    public ProblemDetail introuvable(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(OperationRefuseeException.class)
    public ProblemDetail refusee(OperationRefuseeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail invalide(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(erreur -> erreur.getDefaultMessage())
                .distinct()
                .collect(Collectors.joining(" ; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Saisie invalide : " + detail);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible(Exception e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Requête illisible : vérifiez la métrique, l'opérateur, la sévérité ou le statut demandé");
    }
}
