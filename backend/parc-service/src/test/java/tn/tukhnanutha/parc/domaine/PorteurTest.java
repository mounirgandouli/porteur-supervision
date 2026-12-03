package tn.tukhnanutha.parc.domaine;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PorteurTest {

    private static final Instant T0 = Instant.parse("2026-10-29T10:00:00Z");
    private static final Instant T1 = Instant.parse("2026-10-29T11:00:00Z");

    private Porteur nouveau() {
        return new Porteur("TN-SOU-010", TypePorteur.B, "Sousse", 35.82, 10.63, LocalDate.of(2026, 11, 15), T0);
    }

    @Test
    void unNouveauPorteurEstPlanifieEtSupprimable() {
        Porteur p = nouveau();
        assertEquals(StatutParc.PLANIFIE, p.getStatut());
        assertTrue(p.estSupprimable());
        assertNull(p.getMiseEnServiceAt());
    }

    @Test
    void laPremiereConnexionMetEnServiceUneSeuleFois() {
        Porteur p = nouveau();
        assertTrue(p.enregistrerPremiereConnexion(T1));
        assertEquals(StatutParc.EN_SERVICE, p.getStatut());
        assertEquals(T1, p.getMiseEnServiceAt());

        assertFalse(p.enregistrerPremiereConnexion(T1.plusSeconds(60)), "déjà en service");
        assertEquals(T1, p.getMiseEnServiceAt(), "la date de mise en service ne bouge plus");
        assertFalse(p.estSupprimable());
    }

    @Test
    void unDeplacementGardeLAnciennePosition() {
        Porteur p = nouveau();
        Deplacement d = p.deplacer("Monastir", 35.76, 10.81, "Réaménagement de la place", T1);
        assertEquals("Sousse", d.getAncienneVille());
        assertEquals(35.82, d.getAncienneLatitude());
        assertEquals("Monastir", d.getNouvelleVille());
        assertEquals("Monastir", p.getVille());
        assertEquals(10.81, p.getLongitude());
    }

    @Test
    void unPorteurPlanifieSeCorrigeSansHistorique() {
        Porteur p = nouveau();
        p.corrigerPosition("Monastir", 35.76, 10.81, T1);
        assertEquals("Monastir", p.getVille());
        assertEquals(35.76, p.getLatitude());
        assertEquals(T1, p.getModifieAt());
    }

    @Test
    void unPorteurInstalleNeSeCorrigePlus() {
        Porteur p = nouveau();
        p.enregistrerPremiereConnexion(T1);
        var e = assertThrows(OperationRefuseeException.class, () -> p.corrigerPosition("Monastir", 35.76, 10.81, T1));
        assertTrue(e.getMessage().contains("utilisez un déplacement"));
        assertEquals("Sousse", p.getVille());

        p.mettreEnMaintenance("test", T1);
        assertThrows(OperationRefuseeException.class, () -> p.corrigerPosition("Monastir", 35.76, 10.81, T1));
    }

    @Test
    void onNeDeplacePasUnPorteurALaMemePosition() {
        Porteur p = nouveau();
        assertThrows(OperationRefuseeException.class, () -> p.deplacer("Sousse", 35.82, 10.63, "test", T1));
    }

    @Test
    void seulUnPorteurEnServicePasseEnMaintenance() {
        Porteur p = nouveau();
        assertThrows(OperationRefuseeException.class, () -> p.mettreEnMaintenance("Écran cassé", T1));

        p.enregistrerPremiereConnexion(T1);
        p.mettreEnMaintenance("Écran cassé", T1);
        assertEquals(StatutParc.EN_MAINTENANCE, p.getStatut());
        assertEquals("Écran cassé", p.getMotifMaintenance());

        p.terminerMaintenance(T1);
        assertEquals(StatutParc.EN_SERVICE, p.getStatut());
        assertNull(p.getMotifMaintenance());
        assertThrows(OperationRefuseeException.class, () -> p.terminerMaintenance(T1));
    }

    @Test
    void unPorteurRetireNePeutPlusEtreModifieNiDeplace() {
        Porteur p = nouveau();
        p.retirer("Fin de contrat", T1);
        assertEquals(StatutParc.RETIRE, p.getStatut());
        assertEquals(T1, p.getRetireAt());
        assertFalse(p.estSupprimable(), "un Porteur retiré est archivé, pas supprimé");

        assertThrows(OperationRefuseeException.class, () -> p.modifier(TypePorteur.A, LocalDate.now(), T1));
        assertThrows(OperationRefuseeException.class, () -> p.deplacer("Tunis", 36.8, 10.18, "test", T1));
        assertThrows(OperationRefuseeException.class, () -> p.retirer("encore", T1));
        assertFalse(p.enregistrerPremiereConnexion(T1), "un Porteur retiré ne repasse pas en service");
    }
}
