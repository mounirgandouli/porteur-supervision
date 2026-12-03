package tn.tukhnanutha.interventions.web;

import jakarta.validation.Valid;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.tukhnanutha.interventions.dto.StockDto.MouvementDto;
import tn.tukhnanutha.interventions.dto.StockDto.PieceDto;
import tn.tukhnanutha.interventions.dto.StockDto.Reapprovisionnement;
import tn.tukhnanutha.interventions.service.StockService;

import java.util.List;

/**
 * Stock des pièces. Joignable via la gateway sous /api/interventions/stock (la gateway n'achemine que
 * /api/interventions/** vers ce service) ; /api/stock répond aussi, pour un accès direct au service.
 */
@RestController
@RequestMapping({"/api/interventions/stock", "/api/stock"})
public class StockController {

    private final StockService stock;

    public StockController(StockService stock) {
        this.stock = stock;
    }

    @GetMapping
    public List<PieceDto> lister() {
        return stock.lister();
    }

    @GetMapping("/mouvements")
    public List<MouvementDto> mouvements(@RequestParam(defaultValue = "50") int limite) {
        return stock.mouvements(limite);
    }

    /** Réapprovisionne : la quantité du corps s'ajoute au stock. */
    @PutMapping("/{reference}")
    public PieceDto reapprovisionner(@PathVariable String reference, @Valid @RequestBody Reapprovisionnement demande,
                                     JwtAuthenticationToken utilisateur) {
        return stock.reapprovisionner(reference, demande.quantite(), utilisateur.getName());
    }
}
