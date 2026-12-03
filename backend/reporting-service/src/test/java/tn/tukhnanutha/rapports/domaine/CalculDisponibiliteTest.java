package tn.tukhnanutha.rapports.domaine;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.rapports.domaine.CalculDisponibilite.Durees;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Donnees.Transition;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CalculDisponibiliteTest {

    private static final Instant T0 = Instant.parse("2026-10-30T00:00:00Z");
    private static final long HEURE = Duration.ofHours(1).toMillis();

    private static Instant h(double heures) {
        return T0.plusMillis((long) (heures * HEURE));
    }

    private static Transition statut(double heures, String ancien, String nouveau) {
        return new Transition("P", h(heures), ancien, nouveau);
    }

    private static Transition parc(double heures, String nouveau) {
        return new Transition("P", h(heures), null, nouveau);
    }

    @Test
    void sansChangementLePorteurEstEnServiceDepuisSaPremiereMesure() {
        Durees d = CalculDisponibilite.calculer(List.of(), List.of(), h(2), T0, h(10));
        assertEquals(8 * HEURE, d.enService(), "rien n'est compté avant la première activité");
        assertEquals(100.0, d.taux());
    }

    @Test
    void repartitionEnServiceDegradeHorsLigne() {
        var statuts = List.of(statut(2, "EN_SERVICE", "DEGRADE"), statut(5, "DEGRADE", "HORS_LIGNE"),
                statut(6, "HORS_LIGNE", "EN_SERVICE"));
        Durees d = CalculDisponibilite.calculer(statuts, List.of(), T0, T0, h(10));
        assertEquals(6 * HEURE, d.enService());
        assertEquals(3 * HEURE, d.degrade());
        assertEquals(HEURE, d.horsLigne());
        assertEquals(60.0, d.taux());
        assertEquals(30.0, d.tauxDegrade());
        assertEquals(90.0, d.tauxReseau(), "réseau : tout sauf HORS_LIGNE");
    }

    @Test
    void laMaintenanceEstExclueDuCalcul() {
        var statuts = List.of(statut(5, "EN_SERVICE", "HORS_LIGNE"), statut(7, "HORS_LIGNE", "EN_SERVICE"));
        var maintenance = List.of(parc(4, "EN_MAINTENANCE"), parc(8, "EN_SERVICE"));
        Durees d = CalculDisponibilite.calculer(statuts, maintenance, T0, T0, h(10));
        assertEquals(6 * HEURE, d.total(), "4 h de maintenance retirées");
        assertEquals(0, d.horsLigne(), "le silence pendant la maintenance ne pénalise pas");
        assertEquals(100.0, d.taux());
    }

    @Test
    void lEtatAvantLePremierChangementEstSonAncienStatut() {
        var statuts = List.of(statut(4, "HORS_LIGNE", "EN_SERVICE"));
        Durees d = CalculDisponibilite.calculer(statuts, List.of(), T0, T0, h(10));
        assertEquals(4 * HEURE, d.horsLigne());
        assertEquals(60.0, d.taux());
    }

    @Test
    void unPorteurPlanifieNEstComptéQuApresSaMiseEnService() {
        var parc = List.of(parc(0, "PLANIFIE"), parc(6, "EN_SERVICE"));
        Durees d = CalculDisponibilite.calculer(List.of(), parc, h(1), T0, h(10));
        assertEquals(4 * HEURE, d.total());
    }

    @Test
    void laFenetreDecoupeLesPeriodes() {
        var statuts = List.of(statut(2, "EN_SERVICE", "DEGRADE"), statut(5, "DEGRADE", "EN_SERVICE"));
        Durees d = CalculDisponibilite.calculer(statuts, List.of(), T0, h(4), h(6));
        assertEquals(HEURE, d.degrade());
        assertEquals(HEURE, d.enService());
        assertEquals(Durees.AUCUNE, CalculDisponibilite.calculer(List.of(), List.of(), null, T0, h(5)),
                "sans aucune activité, rien n'est compté");
        assertNull(Durees.AUCUNE.taux());
    }

    @Test
    void disponibiliteDesEcrans() {
        var horaires = List.of(new Horaire("A", T0, 0, 0, 0, 0, 10, 10, 9), new Horaire("D", T0, 0, 0, 0, 0, 10, 0, 0),
                new Horaire("B", T0, 0, 0, 0, 0, 10, 10, 6));
        assertEquals(75.0, CalculDisponibilite.tauxEcrans(horaires), "15 mesures écran allumé sur 20 (type D ignoré)");
        assertNull(CalculDisponibilite.tauxEcrans(List.of()));
    }
}
