package tn.tukhnanutha.parc.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tn.tukhnanutha.parc.domaine.OperationRefuseeException;
import tn.tukhnanutha.parc.service.PorteurIntrouvableException;

import java.util.stream.Collectors;

/** Erreurs renvoyées au format ProblemDetail (RFC 9457) ; le frontend affiche le champ « detail ». */
@RestControllerAdvice
public class GestionErreurs {
    @ExceptionHandler(tn.tukhnanutha.parc.mqtt.BrokerIndisponibleException.class)
    public ProblemDetail broker() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Provisionnement MQTT indisponible ; réessayez ultérieurement");
    }

    @ExceptionHandler(PorteurIntrouvableException.class)
    public ProblemDetail introuvable(PorteurIntrouvableException e) {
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

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail illisible(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Requête illisible : vérifiez le type (A, B, C ou D) et le format des dates (AAAA-MM-JJ)");
    }
}
