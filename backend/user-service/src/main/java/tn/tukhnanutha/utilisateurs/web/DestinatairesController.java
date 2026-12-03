package tn.tukhnanutha.utilisateurs.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;
import tn.tukhnanutha.utilisateurs.dto.DestinataireDto;
import tn.tukhnanutha.utilisateurs.service.UtilisateurService;

import java.util.List;

/**
 * Hors /api : aucune route de la gateway ne publie cette ressource. Réservée au compte de service du service
 * Incidents (voir SecuriteConfig) : aucun utilisateur, même ADMIN, n'y accède.
 */
@RestController
public class DestinatairesController {

    private final UtilisateurService service;

    public DestinatairesController(UtilisateurService service) {
        this.service = service;
    }

    @GetMapping("/interne/destinataires")
    public ResponseEntity<List<DestinataireDto>> destinataires(@RequestParam RoleMetier role,
                                                               @RequestParam(required = false) Filiale filiale) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(service.destinataires(role, filiale));
    }
}
