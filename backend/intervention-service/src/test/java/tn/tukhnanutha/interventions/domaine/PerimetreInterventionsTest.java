package tn.tukhnanutha.interventions.domaine;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PerimetreInterventionsTest {

    private static Intervention intervention(String technicien, String metrique) {
        Intervention i = new Intervention("TN-SOU-001", "Titre", null, Priorite.NORMALE, LocalDate.parse("2026-10-30"),
                "operateur", Instant.parse("2026-10-30T10:00:00Z"));
        if (technicien != null) {
            i.assigner(technicien, technicien);
        }
        if (metrique != null) {
            i.lierAlerte(1L, metrique);
        }
        return i;
    }

    @Test
    void toutVoitTout() {
        assertTrue(PerimetreInterventions.TOUT.inclut(intervention(null, null)));
        assertFalse(PerimetreInterventions.AUCUNE.inclut(intervention("technicien", "BATTERIE_PCT")));
    }

    @Test
    void unTechnicienNeVoitQueLesSiennes() {
        var p = PerimetreInterventions.technicien("technicien");
        assertTrue(p.inclut(intervention("technicien", null)));
        assertFalse(p.inclut(intervention("autre.tech", null)));
        assertFalse(p.inclut(intervention(null, null)), "pas encore assignée");
    }

    @Test
    void unResponsableVoitLesInterventionsLieesAuxAlertesDeSaFiliale() {
        var axgen = PerimetreInterventions.filiale(Filiale.AXGEN);
        var aerolink = PerimetreInterventions.filiale(Filiale.AEROLINK);
        var tpub = PerimetreInterventions.filiale(Filiale.TPUB);

        assertTrue(axgen.inclut(intervention(null, "BATTERIE_PCT")));
        assertTrue(PerimetreInterventions.filiale(Filiale.SPH_AIR).inclut(intervention(null, "BATTERIE_PCT")));
        assertFalse(aerolink.inclut(intervention(null, "BATTERIE_PCT")));
        assertTrue(aerolink.inclut(intervention(null, "HORS_LIGNE")));
        assertTrue(tpub.inclut(intervention(null, "ECRAN_ACTIF")));
        assertFalse(tpub.inclut(intervention(null, null)), "une intervention sans alerte ne relève d'aucune filiale");
        assertFalse(PerimetreInterventions.filiale(Filiale.TDC).inclut(intervention(null, "TEMPERATURE_C")));
        assertTrue(PerimetreInterventions.filiale(Filiale.ANEO).inclut(intervention(null, "TEMPERATURE_C")));
        assertTrue(PerimetreInterventions.filiale(Filiale.TPOT).inclut(intervention(null, null)),
                "TPOT (exploitation) voit toutes les interventions, même sans alerte");
    }
}
