package tn.tukhnanutha.campagnes.web;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.tukhnanutha.campagnes.domaine.Ciblage;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.DonneesInvalidesException;
import tn.tukhnanutha.campagnes.domaine.PeriodeCampagne;
import tn.tukhnanutha.campagnes.domaine.StatutCampagne;
import tn.tukhnanutha.campagnes.domaine.TypePorteur;
import tn.tukhnanutha.campagnes.service.CampagneService;
import tn.tukhnanutha.campagnes.service.CampagneService.DonneesCampagne;
import tn.tukhnanutha.campagnes.web.Dtos.ApercuDto;
import tn.tukhnanutha.campagnes.web.Dtos.CampagneDto;
import tn.tukhnanutha.campagnes.web.Dtos.DemandeCampagne;
import tn.tukhnanutha.campagnes.web.Dtos.DemandeFin;

import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/api/campagnes")
public class CampagneController {

    private final CampagneService service;
    private final tn.tukhnanutha.campagnes.service.ResultatsService resultats;
    private final tn.tukhnanutha.campagnes.rapport.RapportAnnonceurPdf rapportPdf;
    private final java.time.Clock horloge;
    private final java.time.ZoneId fuseau;

    public CampagneController(CampagneService service, tn.tukhnanutha.campagnes.service.ResultatsService resultats,
                              tn.tukhnanutha.campagnes.rapport.RapportAnnonceurPdf rapportPdf, java.time.Clock horloge,
                              tn.tukhnanutha.campagnes.CampagnesProperties proprietes) {
        this.service = service;
        this.resultats = resultats;
        this.rapportPdf = rapportPdf;
        this.horloge = horloge;
        this.fuseau = java.time.ZoneId.of(proprietes.fuseau());
    }

    @GetMapping
    public List<CampagneDto> lister(@RequestParam(required = false) String statut,
                                    @RequestParam(required = false) Long annonceur,
                                    @RequestParam(required = false) String ville) {
        Optional<StatutCampagne> s = Optional.ofNullable(statut).filter(x -> !x.isBlank()).map(x -> {
            try {
                return StatutCampagne.valueOf(x);
            } catch (IllegalArgumentException e) {
                throw new DonneesInvalidesException("Statut inconnu : " + x);
            }
        });
        return service.lister(s, Optional.ofNullable(annonceur), Optional.ofNullable(ville).filter(v -> !v.isBlank()))
                .stream().map(CampagneDto::de).toList();
    }

    @GetMapping("/{id}")
    public CampagneDto obtenir(@PathVariable long id) {
        return CampagneDto.de(service.obtenir(id));
    }

    /** Écrans (A, B, C) que désigne un ciblage : aide du formulaire. */
    @GetMapping("/ecrans")
    public ApercuDto ecrans(@RequestParam(required = false) List<String> villes,
                            @RequestParam(required = false) List<String> types,
                            @RequestParam(required = false) List<String> porteurs) {
        return ApercuDto.de(service.apercuCiblage(ciblage(villes, types, porteurs)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CampagneDto creer(@RequestBody DemandeCampagne d) {
        return CampagneDto.de(service.creer(donnees(d)));
    }

    @PutMapping("/{id}")
    public CampagneDto modifier(@PathVariable long id, @RequestBody DemandeCampagne d) {
        return CampagneDto.de(service.modifier(id, donnees(d)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable long id) {
        service.supprimer(id);
    }

    @PostMapping("/{id}/visuel")
    public CampagneDto televerser(@PathVariable long id, @RequestParam("fichier") MultipartFile fichier)
            throws IOException {
        return CampagneDto.de(service.televerserVisuel(id, fichier.getOriginalFilename(), fichier.getBytes()));
    }

    @GetMapping("/{id}/visuel")
    public ResponseEntity<byte[]> visuel(@PathVariable long id) {
        var f = service.lireVisuel(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.typeMime()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"visuel\"")
                .body(f.octets());
    }

    @GetMapping("/{id}/resultats")
    public ResultatsDto resultats(@PathVariable long id) {
        return ResultatsDto.de(resultats.calculer(id));
    }

    /** Rapport annonceur (PDF) généré à la demande. */
    @GetMapping("/{id}/rapport")
    public ResponseEntity<byte[]> rapport(@PathVariable long id, @RequestParam(defaultValue = "pdf") String format) {
        if (!"pdf".equalsIgnoreCase(format)) {
            throw new DonneesInvalidesException("Format de rapport inconnu : seul « pdf » est disponible");
        }
        byte[] pdf = rapportPdf.generer(ResultatsDto.de(resultats.calculer(id)), horloge.instant(), fuseau);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rapport-annonceur-" + id + ".pdf\"")
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(pdf);
    }

    @PostMapping("/{id}/verification")
    public ApercuDto verifier(@PathVariable long id) {
        return ApercuDto.de(service.verifier(id));
    }

    @PostMapping("/{id}/validation")
    public CampagneDto valider(@PathVariable long id) {
        return CampagneDto.de(service.valider(id));
    }

    @PostMapping("/{id}/suspension")
    public CampagneDto suspendre(@PathVariable long id) {
        return CampagneDto.de(service.suspendre(id));
    }

    @PostMapping("/{id}/reprise")
    public CampagneDto reprendre(@PathVariable long id) {
        return CampagneDto.de(service.reprendre(id));
    }

    @PostMapping("/{id}/brouillon")
    public CampagneDto brouillon(@PathVariable long id) {
        return CampagneDto.de(service.repasserEnBrouillon(id));
    }

    @PatchMapping("/{id}/fin")
    public CampagneDto prolonger(@PathVariable long id, @RequestBody DemandeFin d) {
        return CampagneDto.de(service.prolonger(id, d.dateFin()));
    }

    // --- conversions ---

    private static DonneesCampagne donnees(DemandeCampagne d) {
        List<Creneau> creneaux;
        try {
            creneaux = (d.creneaux() == null ? List.<Dtos.CreneauDto>of() : d.creneaux()).stream()
                    .map(c -> new Creneau(LocalTime.parse(c.debut()), LocalTime.parse(c.fin()))).toList();
        } catch (DateTimeParseException | NullPointerException e) {
            throw new DonneesInvalidesException("Les heures d'un créneau s'écrivent HH:mm");
        }
        return new DonneesCampagne(d.annonceurId(), d.titre(),
                new PeriodeCampagne(d.dateDebut(), d.dateFin()), creneaux, ciblage(d.villes(), d.types(), d.porteurs()));
    }

    private static Ciblage ciblage(List<String> villes, List<String> types, List<String> porteurs) {
        Set<TypePorteur> t = new HashSet<>();
        for (String s : types == null ? List.<String>of() : types) {
            try {
                t.add(TypePorteur.valueOf(s.trim().toUpperCase()));
            } catch (IllegalArgumentException e) {
                throw new DonneesInvalidesException("Type de Porteur inconnu : " + s);
            }
        }
        return new Ciblage(villes == null ? Set.of() : new HashSet<>(villes), t,
                porteurs == null ? Set.of() : new HashSet<>(porteurs));
    }
}
