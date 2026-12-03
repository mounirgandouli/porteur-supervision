package tn.tukhnanutha.interventions.domaine;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Cycle de vie : PLANIFIEE → EN_COURS → TERMINEE, ou ANNULEE ; seul le technicien assigné agit. */
class InterventionTest {

    private static final Instant T0 = Instant.parse("2026-10-30T10:00:00Z");

    private Intervention nouvelle() {
        return new Intervention("TN-SOU-001", "Remplacer la batterie", null, Priorite.HAUTE,
                LocalDate.parse("2026-10-30"), "operateur", T0);
    }

    @Test
    void cycleNominal() {
        Intervention i = nouvelle();
        assertEquals(StatutIntervention.PLANIFIEE, i.getStatut());
        i.assigner("technicien", "Tarek Technicien");
        i.demarrer("technicien", T0.plusSeconds(60));
        assertEquals(StatutIntervention.EN_COURS, i.getStatut());
        i.terminer("technicien", "  Module batterie remplacé, charge 80 %  ", java.util.Map.of(), java.util.Map.of(), T0.plusSeconds(600));

        assertEquals(StatutIntervention.TERMINEE, i.getStatut());
        assertEquals(T0.plusSeconds(60), i.getDateDebut());
        assertEquals(T0.plusSeconds(600), i.getDateFin());
        assertEquals("Module batterie remplacé, charge 80 %", i.getRapport());
    }

    @Test
    void leRapportEstObligatoire() {
        Intervention i = nouvelle();
        i.assigner("technicien", "T");
        i.demarrer("technicien", T0);
        assertThrows(OperationRefuseeException.class, () -> i.terminer("technicien", null, java.util.Map.of(), java.util.Map.of(), T0));
        assertThrows(OperationRefuseeException.class, () -> i.terminer("technicien", "   fait   ", java.util.Map.of(), java.util.Map.of(), T0));
        assertEquals(StatutIntervention.EN_COURS, i.getStatut());
    }

    @Test
    void seulLeTechnicienAssigneDemarreEtTermine() {
        Intervention i = nouvelle();
        assertEquals("Aucun technicien n'est assigné à cette intervention",
                assertThrows(OperationRefuseeException.class, () -> i.demarrer("technicien", T0)).getMessage());
        i.assigner("technicien", "T");
        assertThrows(OperationRefuseeException.class, () -> i.demarrer("autre.tech", T0));
        i.demarrer("technicien", T0);
        assertThrows(OperationRefuseeException.class, () -> i.terminer("autre.tech", "Rapport suffisamment long", java.util.Map.of(), java.util.Map.of(), T0));
    }

    @Test
    void lesTransitionsInterdites() {
        Intervention i = nouvelle();
        i.assigner("technicien", "T");
        assertThrows(OperationRefuseeException.class, () -> i.terminer("technicien", "Rapport suffisamment long", java.util.Map.of(), java.util.Map.of(), T0),
                "on ne termine pas une intervention qui n'a pas démarré");
        i.demarrer("technicien", T0);
        assertThrows(OperationRefuseeException.class, () -> i.demarrer("technicien", T0));
        assertThrows(OperationRefuseeException.class, () -> i.assigner("autre.tech", "A"),
                "pas de réassignation une fois démarrée");
        i.terminer("technicien", "Rapport suffisamment long", java.util.Map.of(), java.util.Map.of(), T0);
        assertThrows(OperationRefuseeException.class, () -> i.annuler("trop tard", T0));
    }

    @Test
    void annulerDepuisPlanifieeOuEnCours() {
        Intervention planifiee = nouvelle();
        planifiee.annuler("  doublon ", T0);
        assertEquals(StatutIntervention.ANNULEE, planifiee.getStatut());
        assertEquals("doublon", planifiee.getMotifAnnulation());
        assertThrows(OperationRefuseeException.class, () -> planifiee.annuler(null, T0));

        Intervention enCours = nouvelle();
        enCours.assigner("technicien", "T");
        enCours.demarrer("technicien", T0);
        enCours.annuler(null, T0.plusSeconds(5));
        assertEquals(StatutIntervention.ANNULEE, enCours.getStatut());
        assertNull(enCours.getMotifAnnulation());
    }
}
