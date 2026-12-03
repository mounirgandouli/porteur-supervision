package tn.tukhnanutha.parc.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.tukhnanutha.parc.mqtt.ProvisionnementMqtt;

/** Hors /api : aucune route gateway ne publie cette ressource. */
@RestController
public class IdentifiantsMqttController {
    private final ProvisionnementMqtt provisionnement;
    public IdentifiantsMqttController(ProvisionnementMqtt provisionnement) { this.provisionnement = provisionnement; }
    @GetMapping("/interne/mqtt/porteurs/{code}")
    public ResponseEntity<ProvisionnementMqtt.AccesMqtt> lire(@PathVariable String code) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(provisionnement.lire(code));
    }
}
