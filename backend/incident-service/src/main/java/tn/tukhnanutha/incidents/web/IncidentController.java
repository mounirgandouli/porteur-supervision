package tn.tukhnanutha.incidents.web;

import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.incidents.domaine.ConfigurationSla;
import tn.tukhnanutha.incidents.domaine.DelaisSla;
import tn.tukhnanutha.incidents.domaine.Priorite;
import tn.tukhnanutha.incidents.domaine.StatutIncident;
import tn.tukhnanutha.incidents.dto.Demandes;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.securite.VisibiliteIncidents;
import tn.tukhnanutha.incidents.service.ConsultationIncidents;
import tn.tukhnanutha.incidents.service.IncidentService;
import tn.tukhnanutha.incidents.service.ServiceSla;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** API des incidents (BF11). Les droits par rôle sont dans SecuriteConfig, le périmètre dans VisibiliteIncidents. */
@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final ConsultationIncidents consultation;
    private final IncidentService service;
    private final ServiceSla sla;
    private final VisibiliteIncidents visibilite;

    public IncidentController(ConsultationIncidents consultation, IncidentService service, ServiceSla sla,
                              VisibiliteIncidents visibilite) {
        this.consultation = consultation;
        this.service = service;
        this.sla = sla;
        this.visibilite = visibilite;
    }

    @GetMapping
    public List<IncidentDto> lister(@RequestParam(required = false) StatutIncident statut,
                                    @RequestParam(required = false) Priorite priorite,
                                    @RequestParam(required = false) String porteur,
                                    @RequestParam(defaultValue = "false") boolean actifs,
                                    Authentication authentification) {
        return consultation.lister(visibilite.perimetre(authentification), statut, priorite, porteur, actifs);
    }

    @GetMapping("/synthese")
    public Demandes.Synthese synthese(Authentication authentification) {
        return consultation.synthese(visibilite.perimetre(authentification));
    }

    @GetMapping("/sla")
    public List<Demandes.SlaPriorite> delais() {
        ConfigurationSla c = sla.courante();
        return Arrays.stream(Priorite.values()).sorted(Comparator.reverseOrder())
                .map(p -> new Demandes.SlaPriorite(p, c.delais(p).acquittementMinutes(), c.delais(p).resolutionMinutes()))
                .toList();
    }

    @PutMapping("/sla/{priorite}")
    public List<Demandes.SlaPriorite> modifierDelais(@PathVariable Priorite priorite,
                                                      @Valid @RequestBody Demandes.Sla demande) {
        sla.modifier(priorite, new DelaisSla(demande.acquittementMinutes(), demande.resolutionMinutes()));
        return delais();
    }

    /** Nombre d'incidents que l'action groupée résoudrait maintenant (affiché dans la confirmation). */
    @GetMapping("/resolvables")
    public Demandes.Resolvables resolvables() {
        return new Demandes.Resolvables(service.resolvables().size());
    }

    @PostMapping("/resolution-groupee")
    public Demandes.ResolutionGroupee resoudreGroupe(@Valid @RequestBody Demandes.Resolution demande,
                                                     Authentication authentification) {
        return new Demandes.ResolutionGroupee(service.resoudreResolvables(authentification.getName(), demande.commentaire()));
    }

    @GetMapping("/{id}")
    public IncidentDto detail(@PathVariable Long id, Authentication authentification) {
        return consultation.detail(id, visibilite.perimetre(authentification));
    }

    @PostMapping("/{id}/acquittement")
    public IncidentDto acquitter(@PathVariable Long id, Authentication authentification) {
        return service.acquitter(id, authentification.getName());
    }

    @PostMapping("/{id}/resolution")
    public IncidentDto resoudre(@PathVariable Long id, @Valid @RequestBody Demandes.Resolution demande,
                                Authentication authentification) {
        return service.resoudre(id, authentification.getName(), demande.commentaire());
    }

    @PostMapping("/{id}/commentaires")
    public IncidentDto commenter(@PathVariable Long id, @Valid @RequestBody Demandes.Commentaire demande,
                                 Authentication authentification) {
        return service.commenter(id, authentification.getName(), demande.texte());
    }
}
