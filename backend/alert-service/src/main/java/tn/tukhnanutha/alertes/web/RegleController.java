package tn.tukhnanutha.alertes.web;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tn.tukhnanutha.alertes.dto.DemandeRegle;
import tn.tukhnanutha.alertes.dto.RegleDto;
import tn.tukhnanutha.alertes.service.RegleService;

import java.util.List;

@RestController
@RequestMapping("/api/regles")
public class RegleController {

    private final RegleService service;

    public RegleController(RegleService service) {
        this.service = service;
    }

    @GetMapping
    public List<RegleDto> lister() {
        return service.lister();
    }

    @GetMapping("/{id}")
    public RegleDto trouver(@PathVariable Long id) {
        return service.trouver(id);
    }

    @PostMapping
    public ResponseEntity<RegleDto> creer(@Valid @RequestBody DemandeRegle demande) {
        RegleDto creee = service.creer(demande);
        var lien = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(creee.id()).toUri();
        return ResponseEntity.created(lien).body(creee);
    }

    @PutMapping("/{id}")
    public RegleDto modifier(@PathVariable Long id, @Valid @RequestBody DemandeRegle demande) {
        return service.modifier(id, demande);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable Long id) {
        service.supprimer(id);
        return ResponseEntity.noContent().build();
    }
}
