package tn.tukhnanutha.interventions.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.interventions.depot.MouvementStockRepository;
import tn.tukhnanutha.interventions.depot.PieceRepository;
import tn.tukhnanutha.interventions.domaine.MouvementStock;
import tn.tukhnanutha.interventions.domaine.OperationRefuseeException;
import tn.tukhnanutha.interventions.domaine.Piece;
import tn.tukhnanutha.interventions.domaine.TypeMouvement;
import tn.tukhnanutha.interventions.dto.StockDto.MouvementDto;
import tn.tukhnanutha.interventions.dto.StockDto.PieceDto;
import tn.tukhnanutha.interventions.dto.StockDto.PieceUtilisee;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Stock des pièces de rechange. Les sorties se font dans la transaction de fin d'intervention : si une pièce est
 * inconnue ou insuffisante, la fin de l'intervention est refusée (409) et rien n'est enregistré.
 */
@Service
public class StockService {

    private static final Logger log = LoggerFactory.getLogger(StockService.class);
    private static final int LIMITE_MOUVEMENTS_MAX = 500;

    private final PieceRepository pieces;
    private final MouvementStockRepository mouvements;
    private final Clock horloge;

    public StockService(PieceRepository pieces, MouvementStockRepository mouvements, Clock horloge) {
        this.pieces = pieces;
        this.mouvements = mouvements;
        this.horloge = horloge;
    }

    @Transactional(readOnly = true)
    public List<PieceDto> lister() {
        return pieces.findAllByOrderByLibelleAsc().stream().map(PieceDto::depuis).toList();
    }

    @Transactional(readOnly = true)
    public List<MouvementDto> mouvements(int limite) {
        int taille = Math.max(1, Math.min(limite, LIMITE_MOUVEMENTS_MAX));
        return mouvements.findAllByOrderByDateDescIdDesc(PageRequest.of(0, taille)).stream().map(MouvementDto::depuis).toList();
    }

    @Transactional
    public PieceDto reapprovisionner(String reference, int quantite, String auteur) {
        Piece piece = pieces.verrouiller(normaliser(reference))
                .orElseThrow(() -> new OperationRefuseeException("Pièce inconnue : " + reference));
        piece.ajouter(quantite);
        mouvements.save(new MouvementStock(horloge.instant(), piece.getReference(), quantite,
                TypeMouvement.REAPPROVISIONNEMENT, null, auteur));
        log.info("Stock {} : +{} par {} (quantité {})", piece.getReference(), quantite, auteur, piece.getQuantite());
        return PieceDto.depuis(piece);
    }

    /**
     * Sort les pièces utilisées par une intervention. Les lignes d'une même référence sont additionnées ; les
     * références sont traitées dans l'ordre alphabétique (verrous pris toujours dans le même ordre).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sortirPourIntervention(Long interventionId, List<PieceUtilisee> utilisees, String auteur, Instant date) {
        if (utilisees == null || utilisees.isEmpty()) {
            return;
        }
        Map<String, Integer> total = new TreeMap<>();
        for (PieceUtilisee u : utilisees) {
            total.merge(normaliser(u.reference()), u.quantite(), Integer::sum);
        }
        total.forEach((reference, quantite) -> {
            Piece piece = pieces.verrouiller(reference)
                    .orElseThrow(() -> new OperationRefuseeException("Pièce inconnue : " + reference));
            piece.retirer(quantite);
            mouvements.save(new MouvementStock(date, reference, -quantite, TypeMouvement.SORTIE_INTERVENTION,
                    interventionId, auteur));
            log.info("Stock {} : -{} pour l'intervention {} (quantité {})", reference, quantite, interventionId,
                    piece.getQuantite());
        });
    }

    private static String normaliser(String reference) {
        return reference == null ? "" : reference.trim().toUpperCase(Locale.ROOT);
    }
}
