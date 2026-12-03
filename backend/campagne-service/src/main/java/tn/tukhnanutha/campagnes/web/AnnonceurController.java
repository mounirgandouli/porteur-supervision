package tn.tukhnanutha.campagnes.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.campagnes.domaine.DonneesInvalidesException;
import tn.tukhnanutha.campagnes.domaine.SecteurAnnonceur;
import tn.tukhnanutha.campagnes.service.CampagneService;
import tn.tukhnanutha.campagnes.web.Dtos.AnnonceurDto;
import tn.tukhnanutha.campagnes.web.Dtos.DemandeAnnonceur;

import java.util.List;

@RestController
@RequestMapping("/api/annonceurs")
public class AnnonceurController {

    private final CampagneService service;

    public AnnonceurController(CampagneService service) {
        this.service = service;
    }

    @GetMapping
    public List<AnnonceurDto> lister() {
        return service.listerAnnonceurs().stream().map(AnnonceurDto::de).toList();
    }

    @GetMapping("/{id}")
    public AnnonceurDto obtenir(@PathVariable long id) {
        return AnnonceurDto.de(service.obtenirAnnonceur(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AnnonceurDto creer(@RequestBody DemandeAnnonceur d) {
        return AnnonceurDto.de(service.creerAnnonceur(d.nom(), d.contactNom(), d.contactCourriel(),
                d.contactTelephone(), secteur(d.secteur())));
    }

    @PutMapping("/{id}")
    public AnnonceurDto modifier(@PathVariable long id, @RequestBody DemandeAnnonceur d) {
        return AnnonceurDto.de(service.modifierAnnonceur(id, d.nom(), d.contactNom(), d.contactCourriel(),
                d.contactTelephone(), secteur(d.secteur()), d.actif()));
    }

    private static SecteurAnnonceur secteur(String valeur) {
        try {
            return valeur == null ? null : SecteurAnnonceur.valueOf(valeur);
        } catch (IllegalArgumentException e) {
            throw new DonneesInvalidesException("Secteur inconnu : " + valeur);
        }
    }
}
