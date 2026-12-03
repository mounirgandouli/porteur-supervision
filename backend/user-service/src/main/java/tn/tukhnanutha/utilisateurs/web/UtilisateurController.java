package tn.tukhnanutha.utilisateurs.web;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tn.tukhnanutha.utilisateurs.dto.ModificationRole;
import tn.tukhnanutha.utilisateurs.dto.MotDePasseTemporaire;
import tn.tukhnanutha.utilisateurs.dto.NouvelUtilisateur;
import tn.tukhnanutha.utilisateurs.dto.TechnicienDto;
import tn.tukhnanutha.utilisateurs.dto.UtilisateurDto;
import tn.tukhnanutha.utilisateurs.service.UtilisateurService;

import java.util.List;

/**
 * Gestion des comptes, ADMIN seulement (voir SecuriteConfig). Volontairement sans DELETE : on désactive.
 * Exception : la liste des techniciens, lue aussi par les opérateurs pour assigner les interventions.
 */
@RestController
@RequestMapping("/api/utilisateurs")
public class UtilisateurController {

    private final UtilisateurService service;

    public UtilisateurController(UtilisateurService service) {
        this.service = service;
    }

    @GetMapping
    public List<UtilisateurDto> lister() {
        return service.lister();
    }

    /** Techniciens assignables (ADMIN et OPERATEUR : ils planifient les interventions). */
    @GetMapping("/techniciens")
    public List<TechnicienDto> techniciens() {
        return service.techniciens();
    }

    /** 201 avec le mot de passe temporaire, à transmettre à l'utilisateur (il n'est plus jamais affiché ensuite). */
    @PostMapping
    public ResponseEntity<MotDePasseTemporaire> creer(@Valid @RequestBody NouvelUtilisateur demande,
                                                      @AuthenticationPrincipal Jwt admin) {
        MotDePasseTemporaire cree = service.creer(demande, nom(admin));
        var lien = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(cree.utilisateur().id()).toUri();
        return ResponseEntity.created(lien).body(cree);
    }

    @PutMapping("/{id}")
    public UtilisateurDto modifierRole(@PathVariable String id, @Valid @RequestBody ModificationRole demande,
                                       @AuthenticationPrincipal Jwt admin) {
        return service.modifierRole(id, demande, admin.getSubject(), nom(admin));
    }

    @PostMapping("/{id}/desactiver")
    public UtilisateurDto desactiver(@PathVariable String id, @AuthenticationPrincipal Jwt admin) {
        return service.desactiver(id, admin.getSubject(), nom(admin));
    }

    @PostMapping("/{id}/reactiver")
    public UtilisateurDto reactiver(@PathVariable String id, @AuthenticationPrincipal Jwt admin) {
        return service.reactiver(id, nom(admin));
    }

    @PostMapping("/{id}/mot-de-passe-temporaire")
    public MotDePasseTemporaire reinitialiserMotDePasse(@PathVariable String id, @AuthenticationPrincipal Jwt admin) {
        return service.reinitialiserMotDePasse(id, nom(admin));
    }

    private static String nom(Jwt admin) {
        String login = admin.getClaimAsString("preferred_username");
        return login != null ? login : admin.getSubject();
    }
}
