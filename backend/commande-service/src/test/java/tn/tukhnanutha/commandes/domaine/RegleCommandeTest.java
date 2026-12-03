package tn.tukhnanutha.commandes.domaine;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RegleCommandeTest {

    private static final EtatPorteur A_EN_SERVICE = new EtatPorteur("TN-SOU-001", "A", "EN_SERVICE", "EN_SERVICE");
    private static final EtatPorteur D_EN_SERVICE = new EtatPorteur("TN-SOU-002", "D", "EN_SERVICE", "EN_SERVICE");

    @Test
    void lesParametresSontNormalises() {
        assertEquals(Map.of("coeur", "ECRAN"), RegleCommande.parametres(TypeCommande.REDEMARRER_COEUR, Map.of("coeur", "ecran")));
        assertEquals(Map.of("actif", false), RegleCommande.parametres(TypeCommande.MODE_ECONOMIE, Map.of("actif", false)));
        assertEquals(Map.of("contenuId", "promo-ramadan_2026"),
                RegleCommande.parametres(TypeCommande.CHANGER_CONTENU_ECRAN, Map.of("contenuId", "promo-ramadan_2026")));
    }

    @Test
    void lesParametresInvalidesSontRefuses() {
        assertThrows(ParametresInvalidesException.class, () -> RegleCommande.parametres(TypeCommande.REDEMARRER_COEUR, null));
        assertThrows(ParametresInvalidesException.class,
                () -> RegleCommande.parametres(TypeCommande.REDEMARRER_COEUR, Map.of("coeur", "MOTEUR")));
        assertThrows(ParametresInvalidesException.class,
                () -> RegleCommande.parametres(TypeCommande.MODE_ECONOMIE, Map.of("actif", "oui")));
        assertThrows(ParametresInvalidesException.class,
                () -> RegleCommande.parametres(TypeCommande.MODE_ECONOMIE, Map.of("actif", true, "luminosite", 10)));
        assertThrows(ParametresInvalidesException.class,
                () -> RegleCommande.parametres(TypeCommande.CHANGER_CONTENU_ECRAN, Map.of("contenuId", "avec espace")));
        assertThrows(ParametresInvalidesException.class,
                () -> RegleCommande.parametres(TypeCommande.CHANGER_CONTENU_ECRAN, Map.of("contenuId", "x".repeat(65))));
    }

    @Test
    void refusSelonLEtatDuPorteur() {
        var ecran = Map.<String, Object>of("coeur", "ROUTEUR");
        assertEquals("Le Porteur TN-X est retiré du parc", assertThrows(OperationRefuseeException.class,
                () -> RegleCommande.verifierApplicable(TypeCommande.REDEMARRER_COEUR, ecran,
                        new EtatPorteur("TN-X", "A", "EN_SERVICE", "RETIRE"))).getMessage());
        assertEquals("Le Porteur TN-X est en maintenance", assertThrows(OperationRefuseeException.class,
                () -> RegleCommande.verifierApplicable(TypeCommande.REDEMARRER_COEUR, ecran,
                        new EtatPorteur("TN-X", "A", "HORS_LIGNE", "EN_MAINTENANCE"))).getMessage());
        assertTrue(assertThrows(OperationRefuseeException.class,
                () -> RegleCommande.verifierApplicable(TypeCommande.REDEMARRER_COEUR, ecran,
                        new EtatPorteur("TN-X", "A", "HORS_LIGNE", "EN_SERVICE"))).getMessage().contains("hors ligne"));
        // un Porteur dégradé est justement celui qu'on veut redémarrer
        assertDoesNotThrow(() -> RegleCommande.verifierApplicable(TypeCommande.REDEMARRER_COEUR, ecran,
                new EtatPorteur("TN-X", "A", "DEGRADE", "EN_SERVICE")));
    }

    @Test
    void lesCommandesDEcranNeSAppliquentPasAuTypeD() {
        assertThrows(OperationRefuseeException.class, () -> RegleCommande.verifierApplicable(
                TypeCommande.CHANGER_CONTENU_ECRAN, Map.of("contenuId", "promo"), D_EN_SERVICE));
        assertThrows(OperationRefuseeException.class, () -> RegleCommande.verifierApplicable(
                TypeCommande.REDEMARRER_COEUR, Map.of("coeur", "ECRAN"), D_EN_SERVICE));
        assertDoesNotThrow(() -> RegleCommande.verifierApplicable(
                TypeCommande.REDEMARRER_COEUR, Map.of("coeur", "ROUTEUR"), D_EN_SERVICE));
        assertDoesNotThrow(() -> RegleCommande.verifierApplicable(
                TypeCommande.MODE_ECONOMIE, Map.of("actif", true), D_EN_SERVICE));
        assertDoesNotThrow(() -> RegleCommande.verifierApplicable(
                TypeCommande.CHANGER_CONTENU_ECRAN, Map.of("contenuId", "promo"), A_EN_SERVICE));
    }
}
