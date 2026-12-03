package tn.tukhnanutha.telemetrie.demo;

import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.telemetrie.service.PorteurIntrouvableException;

import java.util.stream.Collectors;

/**
 * Démonstrations : endpoints réservés aux rôles ADMIN et OPERATEUR ; désactiver en production avec demo.enabled=false.
 */
@RestController
@RequestMapping("/api/demo")
@ConditionalOnProperty(prefix = "demo", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DemoController {

    private static final Logger log = LoggerFactory.getLogger(DemoController.class);

    private final DemoService service;

    public DemoController(DemoService service) {
        this.service = service;
    }

    /** Durées et plafond réellement configurés : l'écran n'a rien à coder en dur. */
    @GetMapping("/configuration")
    public ConfigurationDemoDto configuration() {
        return service.configuration();
    }

    /** 202 : la commande est partie vers le simulateur, son effet arrive avec les envois suivants. */
    @PostMapping("/pannes")
    public ResponseEntity<CommandePanne> forcerPanne(@Valid @RequestBody DemandePanne demande) {
        return ResponseEntity.accepted().body(service.forcerPanne(demande));
    }

    /** Cible un groupe issu du parc supervisé (PARC, VILLE ou TYPE). */
    @PostMapping("/pannes/groupe")
    public ResponseEntity<ResultatPannesGroupe> forcerPannesGroupe(@Valid @RequestBody DemandePannesGroupe demande) {
        return ResponseEntity.accepted().body(service.forcerPannesGroupe(demande));
    }

    // Erreurs au format ProblemDetail (champ « detail » affiché par le frontend), pour ce contrôleur seulement.

    @ExceptionHandler(PorteurIntrouvableException.class)
    public ProblemDetail introuvable(PorteurIntrouvableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
                e.getMessage() + " (ou pas encore simulé, ou retiré)");
    }

    @ExceptionHandler(DemandeRefuseeException.class)
    public ProblemDetail refusee(DemandeRefuseeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    /** Message fixe : l'adresse du broker et le détail de l'erreur restent dans les journaux, pas dans la réponse. */
    @ExceptionHandler(SimulateurInjoignableException.class)
    public ProblemDetail injoignable(SimulateurInjoignableException e) {
        log.warn("Commande de panne non transmise : {}", e.getCause() != null ? e.getCause().getMessage() : e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Simulateur injoignable : la commande n'a pas été transmise, réessayez dans un instant.");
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
                "Requête illisible : types de panne acceptés : " + valeurs(PanneSimulee.values())
                        + " ; sévérités acceptées : " + valeurs(SeveritePanne.values()) + ".");
    }

    private static String valeurs(Enum<?>[] valeurs) {
        return java.util.Arrays.stream(valeurs).map(Enum::name).collect(Collectors.joining(", "));
    }
}
