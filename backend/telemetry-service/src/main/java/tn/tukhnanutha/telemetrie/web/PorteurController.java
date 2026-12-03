package tn.tukhnanutha.telemetrie.web;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.telemetrie.dto.MesureDto;
import tn.tukhnanutha.telemetrie.dto.PorteurDto;
import tn.tukhnanutha.telemetrie.dto.StatistiquesDto;
import tn.tukhnanutha.telemetrie.securite.VisibiliteRaisons;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;

import java.util.List;

@RestController
@RequestMapping("/api")
public class PorteurController {

    private final TelemetrieService service;
    private final VisibiliteRaisons visibilite;

    public PorteurController(TelemetrieService service, VisibiliteRaisons visibilite) {
        this.service = service;
        this.visibilite = visibilite;
    }

    /** Les raisons d'un Porteur sont filtrées comme les alertes : un responsable ne voit que celles de sa filiale. */
    @GetMapping("/porteurs")
    public List<PorteurDto> lister(Authentication utilisateur) {
        return service.lister(visibilite.perimetre(utilisateur));
    }

    @GetMapping("/porteurs/{code}")
    public PorteurDto trouver(@PathVariable String code, Authentication utilisateur) {
        return service.trouver(code, visibilite.perimetre(utilisateur));
    }

    @GetMapping("/porteurs/{code}/mesures")
    public List<MesureDto> mesures(@PathVariable String code,
                                   @RequestParam(defaultValue = "60") int limite) {
        return service.dernieresMesures(code, limite);
    }

    @GetMapping("/statistiques")
    public StatistiquesDto statistiques() {
        return service.statistiques();
    }
}
