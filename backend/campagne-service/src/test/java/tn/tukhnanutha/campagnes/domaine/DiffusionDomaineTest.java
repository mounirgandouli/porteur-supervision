package tn.tukhnanutha.campagnes.domaine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DiffusionDomaineTest {

    static final Instant T0 = Instant.parse("2026-11-10T08:00:00Z");
    static final Duration PEREMPTION = Duration.ofSeconds(60);

    // --- Horloge simulée ---

    @Test
    void horlogeInconnueSansMesureOuApresPeremption() {
        HorlogeSimulee h = new HorlogeSimulee(288, PEREMPTION);
        assertThat(h.heureA(T0)).isEmpty();
        h.observer(LocalTime.of(10, 0), T0);
        assertThat(h.heureA(T0.plusSeconds(30))).isPresent();
        assertThat(h.heureA(T0.plusSeconds(61))).isEmpty();
        assertThat(h.secondesSimulees(T0, T0.plusSeconds(120))).isZero();
    }

    @Test
    void horlogeExtrapoleAvecLAccelerationInitialeEtLaReestime() {
        HorlogeSimulee h = new HorlogeSimulee(288, PEREMPTION);
        h.observer(LocalTime.of(10, 0), T0);
        // 5 s réelles à ×288 = 24 min simulées
        assertThat(h.heureA(T0.plusSeconds(5))).contains(LocalTime.of(10, 24));
        // le simulateur tourne en réalité à ×60 : 25 s réelles = 25 min simulées
        h.observer(LocalTime.of(10, 25), T0.plusSeconds(25));
        assertThat(h.acceleration()).isCloseTo(60, within(0.01));
        assertThat(h.heureA(T0.plusSeconds(30))).contains(LocalTime.of(10, 30));
        assertThat(h.secondesSimulees(T0.plusSeconds(25), T0.plusSeconds(30))).isCloseTo(300, within(0.5));
    }

    @Test
    void horlogePasseMinuit() {
        HorlogeSimulee h = new HorlogeSimulee(288, PEREMPTION);
        h.observer(LocalTime.of(23, 50), T0);
        assertThat(h.heureA(T0.plusSeconds(5))).contains(LocalTime.of(0, 14));
        h.observer(LocalTime.of(0, 3), T0.plusSeconds(30));
        assertThat(h.acceleration()).isCloseTo(((13 * 60) / 30.0), within(0.01));
    }

    @Test
    void horlogeIgnoreUneObservationAnterieure() {
        HorlogeSimulee h = new HorlogeSimulee(288, PEREMPTION);
        h.observer(LocalTime.of(10, 0), T0.plusSeconds(10));
        h.observer(LocalTime.of(9, 0), T0);
        assertThat(h.heureA(T0.plusSeconds(10))).contains(LocalTime.of(10, 0));
    }

    // --- Évaluateur ---

    private static EtatEcran etat(String statut, boolean horsLigne, Instant mesure, Boolean ecran, String contenu,
                                  boolean alerte) {
        return new EtatEcran(statut, horsLigne, mesure, ecran, contenu, alerte, 12);
    }

    private static Optional<CauseInterruption> eval(EtatEcran e) {
        return EvaluateurDiffusion.evaluer(e, "camp-5", T0, PEREMPTION);
    }

    @Test
    void diffuseSeulementSiEnServiceEnLigneEcranAlluméEtBonContenu() {
        assertThat(eval(etat("EN_SERVICE", false, T0.minusSeconds(5), true, "camp-5", false))).isEmpty();
    }

    @Test
    void chaqueCauseDInterruption() {
        Instant frais = T0.minusSeconds(5);
        assertThat(eval(etat("EN_MAINTENANCE", false, frais, true, "camp-5", false))).contains(CauseInterruption.MAINTENANCE);
        assertThat(eval(etat("RETIRE", false, frais, true, "camp-5", false))).contains(CauseInterruption.MAINTENANCE);
        assertThat(eval(etat("PLANIFIE", false, null, null, null, false))).contains(CauseInterruption.MAINTENANCE);
        assertThat(eval(etat("EN_SERVICE", true, frais, true, "camp-5", false))).contains(CauseInterruption.HORS_LIGNE);
        assertThat(eval(etat("EN_SERVICE", false, T0.minusSeconds(61), true, "camp-5", false)))
                .contains(CauseInterruption.HORS_LIGNE);
        assertThat(eval(etat("EN_SERVICE", false, null, null, null, false))).contains(CauseInterruption.HORS_LIGNE);
        assertThat(eval(etat("EN_SERVICE", false, frais, false, "camp-5", false))).contains(CauseInterruption.ECRAN_ETEINT);
        assertThat(eval(etat("EN_SERVICE", false, frais, false, "camp-5", true))).contains(CauseInterruption.PANNE);
        assertThat(eval(etat("EN_SERVICE", false, frais, true, "campagne-standard", false)))
                .contains(CauseInterruption.CONTENU_NON_AFFICHE);
    }

    @Test
    void seuleLExtinctionDeLEcranDeclencheLesIncidents() {
        assertThat(CauseInterruption.values()).filteredOn(CauseInterruption::declencheIncident)
                .containsExactlyInAnyOrder(CauseInterruption.ECRAN_ETEINT, CauseInterruption.PANNE);
    }

    // --- Suivi des interruptions ---

    @Test
    void suiviOuvreFermeEtEnchaineLesCauses() {
        SuiviInterruption s = new SuiviInterruption(30);
        assertThat(s.suivre(Optional.empty(), T0, 0)).isEmpty();

        var ouverture = s.suivre(Optional.of(CauseInterruption.HORS_LIGNE), T0.plusSeconds(5), 100);
        assertThat(ouverture).singleElement().satisfies(t -> {
            assertThat(t.type()).isEqualTo(SuiviInterruption.Type.DEBUT);
            assertThat(t.cause()).isEqualTo(CauseInterruption.HORS_LIGNE);
        });
        assertThat(s.suivre(Optional.of(CauseInterruption.HORS_LIGNE), T0.plusSeconds(10), 1500)).isEmpty();

        var changement = s.suivre(Optional.of(CauseInterruption.CONTENU_NON_AFFICHE), T0.plusSeconds(15), 2900);
        assertThat(changement).hasSize(2);
        assertThat(changement.get(0).type()).isEqualTo(SuiviInterruption.Type.FIN);
        assertThat(changement.get(0).dureeSimS()).isEqualTo(2800);
        assertThat(changement.get(0).dureeReelle()).isEqualTo(Duration.ofSeconds(10));
        assertThat(changement.get(0).listee()).isTrue();
        assertThat(changement.get(1).type()).isEqualTo(SuiviInterruption.Type.DEBUT);

        var fin = s.suivre(Optional.empty(), T0.plusSeconds(20), 4000);
        assertThat(fin).singleElement().satisfies(t -> assertThat(t.dureeSimS()).isEqualTo(1100));
        assertThat(s.interruptionOuverte()).isEmpty();
    }

    @Test
    void microCoupureNonListeeEtFinDeCreneau() {
        SuiviInterruption s = new SuiviInterruption(30);
        s.suivre(Optional.of(CauseInterruption.HORS_LIGNE), T0, 0);
        var fin = s.suivre(Optional.empty(), T0.plusSeconds(1), 10);
        assertThat(fin).singleElement().satisfies(t -> assertThat(t.listee()).isFalse());

        s.suivre(Optional.of(CauseInterruption.ECRAN_ETEINT), T0.plusSeconds(10), 100);
        var clos = s.horsCreneau(T0.plusSeconds(20), 700);
        assertThat(clos).singleElement().satisfies(t -> {
            assertThat(t.listee()).isTrue();
            assertThat(t.cause()).isEqualTo(CauseInterruption.ECRAN_ETEINT);
        });
        assertThat(s.horsCreneau(T0.plusSeconds(30), 800)).isEmpty();
    }

    // --- Cumul et audience ---

    @Test
    void cumulPrevuDiffuseTauxEtAudience() {
        CumulDiffusion c = new CumulDiffusion();
        c.ajouter(600, Optional.empty(), 10);
        c.ajouter(600, Optional.empty(), 20);
        c.ajouter(300, Optional.of(CauseInterruption.ECRAN_ETEINT), 99);
        c.ajouter(0, Optional.empty(), 99);
        c.ajouter(-5, Optional.empty(), 99);
        assertThat(c.prevuS()).isEqualTo(1500);
        assertThat(c.diffuseS()).isEqualTo(1200);
        assertThat(c.taux()).isCloseTo(0.8, within(1e-9));
        assertThat(c.audienceMoyenne()).isCloseTo(15, within(1e-9));
        assertThat(c.perduParCause()).containsEntry(CauseInterruption.ECRAN_ETEINT, 300.0);
        assertThat(new CumulDiffusion().taux()).isZero();
        assertThat(new CumulDiffusion().audienceMoyenne()).isZero();
    }

    @Test
    void audienceDeLaCampagneSommeLesMoyennesParEcran() {
        CumulDiffusion a = new CumulDiffusion();
        a.ajouter(3600, Optional.empty(), 10);
        CumulDiffusion b = new CumulDiffusion();
        b.ajouter(1800, Optional.empty(), 30);
        var r = CalculAudience.calculer(List.of(a, b));
        assertThat(r.audienceEstimee()).isCloseTo(40, within(1e-9));
        assertThat(r.utilisateurHeures()).isCloseTo(10 + 15, within(1e-9));
    }
}
