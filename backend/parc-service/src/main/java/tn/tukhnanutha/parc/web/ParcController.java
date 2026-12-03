package tn.tukhnanutha.parc.web;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tn.tukhnanutha.parc.dto.DemandeDeplacement;
import tn.tukhnanutha.parc.dto.DemandeMotif;
import tn.tukhnanutha.parc.dto.DeplacementDto;
import tn.tukhnanutha.parc.dto.ModificationPorteur;
import tn.tukhnanutha.parc.dto.NouveauPorteur;
import tn.tukhnanutha.parc.dto.PorteurDto;
import tn.tukhnanutha.parc.service.ParcService;

import java.util.List;

@RestController
@RequestMapping("/api/parc/porteurs")
public class ParcController {

    private final ParcService service;

    public ParcController(ParcService service) {
        this.service = service;
    }

    @GetMapping
    public List<PorteurDto> lister(@RequestParam(defaultValue = "false") boolean inclureRetires) {
        return service.lister(inclureRetires);
    }

    @GetMapping("/{code}")
    public PorteurDto trouver(@PathVariable String code) {
        return service.trouver(code);
    }

    @PostMapping
    public ResponseEntity<PorteurDto> ajouter(@Valid @RequestBody NouveauPorteur demande) {
        PorteurDto cree = service.ajouter(demande);
        var lien = ServletUriComponentsBuilder.fromCurrentRequest().path("/{code}").buildAndExpand(cree.code()).toUri();
        return ResponseEntity.created(lien).header("Cache-Control", "no-store").body(cree);
    }

    @PutMapping("/{code}")
    public PorteurDto modifier(@PathVariable String code, @Valid @RequestBody ModificationPorteur demande) {
        return service.modifier(code, demande);
    }

    @GetMapping("/{code}/deplacements")
    public List<DeplacementDto> deplacements(@PathVariable String code) {
        return service.deplacements(code);
    }

    @PostMapping("/{code}/deplacements")
    public ResponseEntity<DeplacementDto> deplacer(@PathVariable String code,
                                                   @Valid @RequestBody DemandeDeplacement demande) {
        return ResponseEntity.status(201).body(service.deplacer(code, demande));
    }

    @PostMapping("/{code}/maintenance")
    public PorteurDto mettreEnMaintenance(@PathVariable String code, @Valid @RequestBody DemandeMotif demande) {
        return service.mettreEnMaintenance(code, demande.motif());
    }

    @DeleteMapping("/{code}/maintenance")
    public PorteurDto terminerMaintenance(@PathVariable String code) {
        return service.terminerMaintenance(code);
    }

    @PostMapping("/{code}/retrait")
    public PorteurDto retirer(@PathVariable String code, @Valid @RequestBody DemandeMotif demande) {
        return service.retirer(code, demande.motif());
    }

    @DeleteMapping("/{code}")
    public ResponseEntity<Void> supprimer(@PathVariable String code) {
        service.supprimer(code);
        return ResponseEntity.noContent().build();
    }
}
