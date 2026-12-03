package tn.tukhnanutha.campagnes.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import tn.tukhnanutha.campagnes.domaine.ConflitsDetectesException;
import tn.tukhnanutha.campagnes.domaine.DonneesInvalidesException;
import tn.tukhnanutha.campagnes.domaine.OperationRefuseeException;
import tn.tukhnanutha.campagnes.service.RessourceIntrouvableException;

/** Erreurs au format ProblemDetail (RFC 9457) ; le frontend affiche le champ « detail ». */
@RestControllerAdvice
public class GestionErreurs {

    @ExceptionHandler(RessourceIntrouvableException.class)
    public ProblemDetail introuvable(RessourceIntrouvableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** 409 avec la liste des conflits (écrans et créneaux concernés). */
    @ExceptionHandler(ConflitsDetectesException.class)
    public ProblemDetail conflits(ConflitsDetectesException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        p.setProperty("conflits", e.conflits());
        return p;
    }

    @ExceptionHandler(OperationRefuseeException.class)
    public ProblemDetail refusee(OperationRefuseeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(DonneesInvalidesException.class)
    public ProblemDetail invalide(DonneesInvalidesException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail tropGros(MaxUploadSizeExceededException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Le fichier dépasse 5 Mo");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ProblemDetail fichierManquant(MissingServletRequestPartException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Aucun fichier envoyé (champ « fichier »)");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail illisible(Exception e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Requête illisible : vérifiez les dates (AAAA-MM-JJ), les heures (HH:mm) et les valeurs envoyées");
    }
}
