package tn.tukhnanutha.commandes.web;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.commandes.dto.CommandeDto;
import tn.tukhnanutha.commandes.dto.DemandeCommande;
import tn.tukhnanutha.commandes.service.CommandeService;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/commandes")
public class CommandeController {

    private final CommandeService service;

    public CommandeController(CommandeService service) {
        this.service = service;
    }

    /** Envoi (ADMIN, OPERATEUR) : 201 avec la commande, déjà ENVOYEE ou ECHOUEE si le broker est injoignable. */
    @PostMapping
    public ResponseEntity<CommandeDto> envoyer(@Valid @RequestBody DemandeCommande demande,
                                               @AuthenticationPrincipal Jwt jwt,
                                               org.springframework.security.core.Authentication authentification) {
        // le compte de service Campagnes ne peut que changer le contenu d'un écran
        if (tn.tukhnanutha.commandes.securite.CompteServiceCampagnes.est(authentification)
                && demande.type() != tn.tukhnanutha.commandes.domaine.TypeCommande.CHANGER_CONTENU_ECRAN) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Ce compte de service ne peut envoyer que des changements de contenu d'écran");
        }
        String auteur = jwt.getClaimAsString("preferred_username");
        CommandeDto commande = service.envoyer(demande, auteur != null ? auteur : jwt.getSubject(), jwt.getTokenValue());
        return ResponseEntity.created(URI.create("/api/commandes/" + commande.id())).body(commande);
    }

    /** Historique, les plus récentes d'abord ; ?porteur=CODE pour un seul Porteur. */
    @GetMapping
    public List<CommandeDto> lister(@RequestParam(required = false) String porteur,
                                    @RequestParam(defaultValue = "20") int limite) {
        return service.lister(porteur, limite);
    }

    @GetMapping("/{id}")
    public CommandeDto trouver(@PathVariable Long id) {
        return service.trouver(id);
    }
}
