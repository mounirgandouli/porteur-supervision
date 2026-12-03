package tn.tukhnanutha.interventions.web;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.interventions.domaine.Priorite;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.PieceRemplacee;
import tn.tukhnanutha.interventions.domaine.StatutIntervention;
import tn.tukhnanutha.interventions.dto.Demandes;
import tn.tukhnanutha.interventions.dto.EquipementDto;
import tn.tukhnanutha.interventions.dto.InterventionDto;
import tn.tukhnanutha.interventions.dto.HistoriqueEquipementDto;
import tn.tukhnanutha.interventions.dto.NouvelleIntervention;
import tn.tukhnanutha.interventions.securite.VisibiliteInterventions;
import tn.tukhnanutha.interventions.service.InterventionService;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** API des interventions ; les droits par rôle sont dans SecuriteConfig, le périmètre de lecture dans VisibiliteInterventions. */
@RestController
@RequestMapping("/api/interventions")
public class InterventionController {

    private final InterventionService service;
    private final VisibiliteInterventions visibilite;

    public InterventionController(InterventionService service, VisibiliteInterventions visibilite) {
        this.service = service;
        this.visibilite = visibilite;
    }

    @PostMapping
    public ResponseEntity<InterventionDto> creer(@Valid @RequestBody NouvelleIntervention demande,
                                                 JwtAuthenticationToken utilisateur) {
        InterventionDto creee = service.creer(demande, utilisateur.getName(), utilisateur.getToken().getTokenValue());
        return ResponseEntity.created(URI.create("/api/interventions/" + creee.id())).body(creee);
    }

    /** Filtres facultatifs ; un technicien ne reçoit que les siennes, un responsable celles de sa filiale. */
    @GetMapping
    public List<InterventionDto> lister(@RequestParam(required = false) StatutIntervention statut,
                                        @RequestParam(required = false) String technicien,
                                        @RequestParam(required = false) Priorite priorite,
                                        @RequestParam(required = false) String porteur,
                                        @RequestParam(required = false)
                                        @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
                                        java.time.LocalDate datePrevue,
                                        JwtAuthenticationToken utilisateur) {
        return service.lister(statut, technicien, priorite, porteur, datePrevue, visibilite.perimetre(utilisateur));
    }

    @GetMapping("/{id}")
    public InterventionDto trouver(@PathVariable Long id, JwtAuthenticationToken utilisateur) {
        return service.trouver(id, visibilite.perimetre(utilisateur));
    }

    @GetMapping("/equipements")
    public List<HistoriqueEquipementDto> historiqueEquipements(@RequestParam(required = false) String porteur,
                                                                JwtAuthenticationToken utilisateur) {
        return service.historiqueEquipements(porteur, visibilite.perimetre(utilisateur));
    }

    @PostMapping("/equipements")
    public ResponseEntity<EquipementDto> installerEquipement(@Valid @RequestBody Demandes.NouvelEquipement demande,
                                                                    JwtAuthenticationToken utilisateur) {
        var installe = service.installerEquipement(demande.porteurCode(), demande.domaine(), demande.reference(),
                demande.numeroSerie(), utilisateur.getName(), utilisateur.getToken().getTokenValue());
        return ResponseEntity.created(URI.create("/api/interventions/equipements?porteur=" + installe.porteurCode()))
                .body(installe);
    }

    @PutMapping("/{id}/technicien")
    public InterventionDto assigner(@PathVariable Long id, @Valid @RequestBody Demandes.Assignation demande,
                                    JwtAuthenticationToken utilisateur) {
        return service.assigner(id, demande.technicien(), utilisateur.getName(), utilisateur.getToken().getTokenValue(),
                visibilite.perimetre(utilisateur));
    }

    @PostMapping("/{id}/demarrer")
    public InterventionDto demarrer(@PathVariable Long id, JwtAuthenticationToken utilisateur) {
        return service.demarrer(id, utilisateur.getName(), visibilite.perimetre(utilisateur));
    }

    @PostMapping("/{id}/terminer")
    public InterventionDto terminer(@PathVariable Long id, @Valid @RequestBody Demandes.Fin demande,
                                    JwtAuthenticationToken utilisateur) {
        return service.terminer(id, new InterventionService.FinIntervention(utilisateur.getName(), demande.rapport(),
                demande.resultatsControle(), convertirPieces(demande.piecesRemplacees()), demande.piecesUtilisees()),
                visibilite.perimetre(utilisateur));
    }

    @PostMapping("/{id}/annuler")
    public InterventionDto annuler(@PathVariable Long id, @Valid @RequestBody(required = false) Demandes.Annulation demande,
                                   JwtAuthenticationToken utilisateur) {
        return service.annuler(id, demande == null ? null : demande.motif(), utilisateur.getName(),
                visibilite.perimetre(utilisateur));
    }

    private Map<DomaineControle, PieceRemplacee> convertirPieces(Map<DomaineControle, Demandes.PieceRemplaceeDemande> pieces) {
        if (pieces == null) return Map.of();
        return pieces.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                e -> new PieceRemplacee(e.getValue().reference(), e.getValue().numeroSerie())));
    }
}
