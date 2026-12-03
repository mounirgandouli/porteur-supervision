package tn.tukhnanutha.alertes.web;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.dto.AlerteDto;
import tn.tukhnanutha.alertes.securite.VisibiliteAlertes;
import tn.tukhnanutha.alertes.service.AlerteService;

import java.util.List;

@RestController
@RequestMapping("/api/alertes")
public class AlerteController {

    private final AlerteService service;
    private final VisibiliteAlertes visibilite;

    public AlerteController(AlerteService service, VisibiliteAlertes visibilite) {
        this.service = service;
        this.visibilite = visibilite;
    }

    /**
     * Ex. /api/alertes?statut=OUVERTE&statut=ACQUITTEE ; sans filtre : toutes, des plus récentes aux plus anciennes.
     * Un responsable de filiale ne reçoit que les alertes de sa filiale (voir VisibiliteAlertes).
     */
    @GetMapping
    public List<AlerteDto> lister(@RequestParam(required = false) List<StatutAlerte> statut,
                                  @RequestParam(defaultValue = "200") int limite, Authentication utilisateur) {
        return service.lister(statut, limite, visibilite.perimetre(utilisateur));
    }

    @GetMapping("/{id}")
    public AlerteDto trouver(@PathVariable Long id, Authentication utilisateur) {
        return service.trouver(id, visibilite.perimetre(utilisateur));
    }

    @PostMapping("/{id}/acquitter")
    public AlerteDto acquitter(@PathVariable Long id) {
        return service.acquitter(id);
    }

    @PostMapping("/{id}/resoudre")
    public AlerteDto resoudre(@PathVariable Long id) {
        return service.resoudre(id);
    }

    @PostMapping("/{id}/cloturer")
    public AlerteDto cloturer(@PathVariable Long id) {
        return service.cloturer(id);
    }
}
