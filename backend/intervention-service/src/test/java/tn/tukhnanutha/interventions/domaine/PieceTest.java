package tn.tukhnanutha.interventions.domaine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Règles du stock d'une pièce (sans Spring). */
class PieceTest {

    private Piece batterie() {
        return new Piece("BATTERIE", "Batterie", 3, 2);
    }

    @Test
    void retirerDecompteLeStock() {
        Piece p = batterie();
        p.retirer(1);
        assertEquals(2, p.getQuantite());
        p.retirer(2);
        assertEquals(0, p.getQuantite());
    }

    @Test
    void stockInsuffisantEstRefuseSansToucherLaQuantite() {
        Piece p = batterie();
        var e = assertThrows(OperationRefuseeException.class, () -> p.retirer(4));
        assertTrue(e.getMessage().contains("Stock insuffisant") && e.getMessage().contains("3 disponible(s), 4 demandée(s)"));
        assertEquals(3, p.getQuantite());
    }

    @Test
    void quantiteNulleOuNegativeEstRefusee() {
        Piece p = batterie();
        assertThrows(OperationRefuseeException.class, () -> p.retirer(0));
        assertThrows(OperationRefuseeException.class, () -> p.retirer(-1));
        assertThrows(OperationRefuseeException.class, () -> p.ajouter(0));
        assertEquals(3, p.getQuantite());
    }

    @Test
    void stockBasQuandLaQuantiteEstAuSeuilOuEnDessous() {
        Piece p = batterie();
        assertFalse(p.stockBas());   // 3 > 2
        p.retirer(1);
        assertTrue(p.stockBas());    // 2 = seuil
        p.retirer(1);
        assertTrue(p.stockBas());    // 1 < seuil
    }

    @Test
    void reapprovisionnerAjouteEtPeutSortirDuStockBas() {
        Piece p = batterie();
        p.retirer(2);
        assertTrue(p.stockBas());
        p.ajouter(4);
        assertEquals(5, p.getQuantite());
        assertFalse(p.stockBas());
        assertThrows(OperationRefuseeException.class, () -> p.ajouter(Piece.QUANTITE_MAX));
    }

    @Test
    void quantiteOuSeuilNegatifsInterditsALaCreation() {
        assertThrows(IllegalArgumentException.class, () -> new Piece("X", "X", -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Piece("X", "X", 0, -1));
    }
}
