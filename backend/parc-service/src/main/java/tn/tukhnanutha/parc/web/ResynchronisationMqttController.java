package tn.tukhnanutha.parc.web;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.parc.mqtt.ReconciliationMqtt;

/**
 * Resynchronisation à la demande (ADMIN, via la règle {@code /api/parc/**}) : réapplique les rôles et ACL de
 * {@code mqtt/roles.json}, rechiffre les secrets avec la clé courante et réaligne les comptes du broker.
 */
@RestController
@RequestMapping("/api/parc/mqtt")
public class ResynchronisationMqttController {
    private final ObjectProvider<ReconciliationMqtt> reconciliation;

    public ResynchronisationMqttController(ObjectProvider<ReconciliationMqtt> reconciliation) {
        this.reconciliation = reconciliation;
    }

    /** @param forcer réaligne aussi les mots de passe des comptes déjà en place (coupe les sessions ouvertes) */
    @PostMapping("/resynchronisation")
    public ResponseEntity<?> resynchroniser(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean forcer) {
        ReconciliationMqtt service = reconciliation.getIfAvailable();
        if (service == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "Le provisionnement MQTT est désactivé sur ce service"));
        }
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(service.passeComplete(forcer));
    }
}
