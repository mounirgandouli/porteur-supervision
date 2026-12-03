package tn.tukhnanutha.campagnes.domaine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CampagneEtConflitsTest {

    static final LocalDate AUJOURDHUI = LocalDate.of(2026, 11, 10);
    static final Instant T0 = Instant.parse("2026-11-10T08:00:00Z");

    static Creneau cr(String d, String f) {
        return new Creneau(LocalTime.parse(d), LocalTime.parse(f));
    }

    static Campagne brouillon(String titre, String debut, String fin, Creneau... creneaux) {
        return new Campagne(1L, titre, new PeriodeCampagne(LocalDate.parse(debut), LocalDate.parse(fin)),
                List.of(creneaux), new Ciblage(Set.of("Tunis"), null, null), AUJOURDHUI);
    }

    static Campagne planifiee(long id, String titre, String debut, String fin, List<String> ecrans, Creneau... creneaux) {
        return new Campagne(id, 1L, titre, new PeriodeCampagne(LocalDate.parse(debut), LocalDate.parse(fin)),
                List.of(creneaux), new Ciblage(Set.of("Tunis"), null, null), StatutCampagne.PLANIFIEE, ecrans, true, T0);
    }

    static final List<EcranParc> RESOLUS = List.of(new EcranParc("P-001", "Tunis", TypePorteur.A, "EN_SERVICE"));

    @Test
    void validationFigeLaListeDesEcransEtPlanifie() {
        Campagne c = brouillon("Soldes", "2026-11-12", "2026-11-20", cr("18:00", "20:00"));
        c.visuelTeleverse();
        c.valider(RESOLUS, List.of(), T0, AUJOURDHUI);
        assertThat(c.statut()).isEqualTo(StatutCampagne.PLANIFIEE);
        assertThat(c.ecransFiges()).containsExactly("P-001");
        assertThat(c.valideeLe()).isEqualTo(T0);
    }

    @Test
    void validationRefuseeSansVisuelSansEcranOuAvecConflit() {
        Campagne c = brouillon("Soldes", "2026-11-12", "2026-11-20", cr("18:00", "20:00"));
        assertThatThrownBy(() -> c.valider(RESOLUS, List.of(), T0, AUJOURDHUI))
                .isInstanceOf(OperationRefuseeException.class).hasMessageContaining("visuel");
        c.visuelTeleverse();
        assertThatThrownBy(() -> c.valider(List.of(), List.of(), T0, AUJOURDHUI))
                .isInstanceOf(OperationRefuseeException.class).hasMessageContaining("Aucun écran");
        Conflit conflit = new Conflit(9L, "Autre", List.of("P-001"), List.of("18:00–20:00"));
        assertThatThrownBy(() -> c.valider(RESOLUS, List.of(conflit), T0, AUJOURDHUI))
                .isInstanceOfSatisfying(ConflitsDetectesException.class,
                        e -> assertThat(e.conflits()).containsExactly(conflit));
        assertThat(c.statut()).isEqualTo(StatutCampagne.BROUILLON);
        assertThat(c.ecransFiges()).isEmpty();
    }

    @Test
    void passageAutomatiqueSelonLaDate() {
        Campagne c = planifiee(2, "Xyz", "2026-11-12", "2026-11-14", List.of("P-001"), cr("08:00", "09:00"));
        assertThat(c.synchroniserAvecDate(LocalDate.parse("2026-11-11"))).isFalse();
        assertThat(c.synchroniserAvecDate(LocalDate.parse("2026-11-12"))).isTrue();
        assertThat(c.statut()).isEqualTo(StatutCampagne.EN_COURS);
        assertThat(c.synchroniserAvecDate(LocalDate.parse("2026-11-14"))).isFalse();
        assertThat(c.synchroniserAvecDate(LocalDate.parse("2026-11-15"))).isTrue();
        assertThat(c.statut()).isEqualTo(StatutCampagne.TERMINEE);
        assertThat(c.synchroniserAvecDate(LocalDate.parse("2026-11-16"))).isFalse();
    }

    @Test
    void transitionsInterditesEtCycleSuspensionReprise() {
        Campagne b = brouillon("Soldes", "2026-11-12", "2026-11-20", cr("18:00", "20:00"));
        assertThatThrownBy(b::suspendre).isInstanceOf(OperationRefuseeException.class);
        assertThatThrownBy(() -> b.reprendre(List.of(), AUJOURDHUI)).isInstanceOf(OperationRefuseeException.class);
        assertThatThrownBy(b::repasserEnBrouillon).isInstanceOf(OperationRefuseeException.class);
        assertThat(b.supprimable()).isTrue();

        Campagne c = planifiee(2, "Xyz", "2026-11-10", "2026-11-14", List.of("P-001"), cr("08:00", "09:00"));
        c.synchroniserAvecDate(AUJOURDHUI);
        assertThat(c.statut()).isEqualTo(StatutCampagne.EN_COURS);
        c.suspendre();
        assertThat(c.statut()).isEqualTo(StatutCampagne.SUSPENDUE);
        assertThat(c.statut().occupeLesEcrans()).isFalse();
        Conflit conflit = new Conflit(9L, "Autre", List.of("P-001"), List.of("08:00–09:00"));
        assertThatThrownBy(() -> c.reprendre(List.of(conflit), AUJOURDHUI)).isInstanceOf(ConflitsDetectesException.class);
        c.reprendre(List.of(), AUJOURDHUI);
        assertThat(c.statut()).isEqualTo(StatutCampagne.EN_COURS);
        assertThat(c.supprimable()).isFalse();
        assertThatThrownBy(() -> c.modifier(1L, "Y", c.periode(), c.creneaux(), c.ciblage(), AUJOURDHUI))
                .isInstanceOf(OperationRefuseeException.class);
    }

    @Test
    void repasserEnBrouillonVideLaListeFigee() {
        Campagne c = planifiee(2, "Xyz", "2026-11-12", "2026-11-14", List.of("P-001"), cr("08:00", "09:00"));
        c.repasserEnBrouillon();
        assertThat(c.statut()).isEqualTo(StatutCampagne.BROUILLON);
        assertThat(c.ecransFiges()).isEmpty();
    }

    @Test
    void prolongationSeulementEnCoursEtVersLeFutur() {
        Campagne c = planifiee(2, "Xyz", "2026-11-10", "2026-11-14", List.of("P-001"), cr("08:00", "09:00"));
        assertThatThrownBy(() -> c.prolonger(LocalDate.parse("2026-11-20"), List.of()))
                .isInstanceOf(OperationRefuseeException.class);
        c.synchroniserAvecDate(AUJOURDHUI);
        assertThatThrownBy(() -> c.prolonger(LocalDate.parse("2026-11-14"), List.of()))
                .isInstanceOf(DonneesInvalidesException.class);
        c.prolonger(LocalDate.parse("2026-11-20"), List.of());
        assertThat(c.periode().fin()).isEqualTo(LocalDate.parse("2026-11-20"));
    }

    @Test
    void donneesInvalides() {
        assertThatThrownBy(() -> brouillon("ab", "2026-11-12", "2026-11-20", cr("18:00", "20:00")))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("titre");
        assertThatThrownBy(() -> brouillon("Soldes", "2026-11-09", "2026-11-20", cr("18:00", "20:00")))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("passée");
        assertThatThrownBy(() -> brouillon("Soldes", "2026-11-12", "2026-11-20", cr("18:00", "20:00"), cr("19:00", "21:00")))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("se chevauchent");
        assertThatThrownBy(() -> new Campagne(1L, "Soldes", new PeriodeCampagne(AUJOURDHUI, AUJOURDHUI), List.of(),
                new Ciblage(Set.of("Tunis"), null, null), AUJOURDHUI)).isInstanceOf(DonneesInvalidesException.class);
        assertThatThrownBy(() -> new Campagne(1L, "Soldes", new PeriodeCampagne(AUJOURDHUI, AUJOURDHUI),
                List.of(cr("08:00", "09:00")), new Ciblage(null, null, null), AUJOURDHUI))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("Le ciblage est vide");
    }

    // --- Détection des conflits ---

    @Test
    void conflitMemeEcranMemeCreneauListeLesEcransEtLesCreneaux() {
        Campagne existante = planifiee(5, "Rentrée", "2026-11-10", "2026-11-30", List.of("P-001", "P-002", "P-003"),
                cr("18:00", "20:00"));
        Campagne.Candidat nouvelle = new Campagne.Candidat(null,
                new PeriodeCampagne(LocalDate.parse("2026-11-25"), LocalDate.parse("2026-12-05")),
                List.of(cr("19:00", "21:00")), List.of("P-002", "P-003", "P-009"));
        List<Conflit> conflits = DetecteurConflits.detecter(nouvelle, List.of(existante));
        assertThat(conflits).hasSize(1);
        assertThat(conflits.get(0).campagneId()).isEqualTo(5L);
        assertThat(conflits.get(0).ecrans()).containsExactly("P-002", "P-003");
        assertThat(conflits.get(0).creneaux()).containsExactly("19:00–21:00 / 18:00–20:00");
    }

    @Test
    void pasDeConflitSiPeriodeCreneauOuEcransDifferents() {
        Campagne existante = planifiee(5, "Rentrée", "2026-11-10", "2026-11-30", List.of("P-001"), cr("18:00", "20:00"));
        PeriodeCampagne chevauche = new PeriodeCampagne(LocalDate.parse("2026-11-20"), LocalDate.parse("2026-12-05"));
        assertThat(DetecteurConflits.detecter(
                new Campagne.Candidat(null, chevauche, List.of(cr("20:00", "22:00")), List.of("P-001")),
                List.of(existante))).as("créneaux contigus").isEmpty();
        assertThat(DetecteurConflits.detecter(
                new Campagne.Candidat(null, chevauche, List.of(cr("18:00", "20:00")), List.of("P-007")),
                List.of(existante))).as("autres écrans").isEmpty();
        assertThat(DetecteurConflits.detecter(
                new Campagne.Candidat(null,
                        new PeriodeCampagne(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-05")),
                        List.of(cr("18:00", "20:00")), List.of("P-001")),
                List.of(existante))).as("autres dates").isEmpty();
    }

    @Test
    void seulesLesCampagnesPlanifieesOuEnCoursOccupentLEcran() {
        Campagne suspendue = planifiee(5, "Sss", "2026-11-10", "2026-11-30", List.of("P-001"), cr("18:00", "20:00"));
        suspendue.suspendre();
        Campagne terminee = new Campagne(6L, 1L, "Ttt", new PeriodeCampagne(LocalDate.parse("2026-11-10"),
                LocalDate.parse("2026-11-30")), List.of(cr("18:00", "20:00")), new Ciblage(Set.of("Tunis"), null, null),
                StatutCampagne.TERMINEE, List.of("P-001"), true, T0);
        Campagne.Candidat c = new Campagne.Candidat(null,
                new PeriodeCampagne(LocalDate.parse("2026-11-12"), LocalDate.parse("2026-11-14")),
                List.of(cr("18:00", "20:00")), List.of("P-001"));
        assertThat(DetecteurConflits.detecter(c, List.of(suspendue, terminee))).isEmpty();
    }

    @Test
    void conflitAvecCreneauQuiFranchitMinuitEtSansSeComparerALuiMeme() {
        Campagne existante = planifiee(5, "Nuit", "2026-11-10", "2026-11-30", List.of("P-001"), cr("23:00", "01:00"));
        Campagne.Candidat c = new Campagne.Candidat(7L,
                new PeriodeCampagne(LocalDate.parse("2026-11-12"), LocalDate.parse("2026-11-14")),
                List.of(cr("00:30", "02:00")), List.of("P-001"));
        assertThat(DetecteurConflits.detecter(c, List.of(existante))).hasSize(1);
        Campagne.Candidat elleMeme = new Campagne.Candidat(5L, existante.periode(), existante.creneaux(), List.of("P-001"));
        assertThat(DetecteurConflits.detecter(elleMeme, List.of(existante))).isEmpty();
    }

    // --- Plan de diffusion ---

    @Test
    void contenuVouluSelonLeJourLHeureEtLEcran() {
        Campagne c = planifiee(5, "Rentrée", "2026-11-10", "2026-11-30", List.of("P-001"), cr("18:00", "20:00"));
        c.synchroniserAvecDate(AUJOURDHUI);
        assertThat(PlanDiffusion.contenuAttendu("P-001", AUJOURDHUI, LocalTime.of(19, 0), List.of(c))).isEqualTo("camp-5");
        assertThat(PlanDiffusion.contenuAttendu("P-001", AUJOURDHUI, LocalTime.of(20, 0), List.of(c)))
                .isEqualTo(PlanDiffusion.CONTENU_PAR_DEFAUT);
        assertThat(PlanDiffusion.contenuAttendu("P-009", AUJOURDHUI, LocalTime.of(19, 0), List.of(c)))
                .isEqualTo(PlanDiffusion.CONTENU_PAR_DEFAUT);
        assertThat(PlanDiffusion.contenuAttendu("P-001", LocalDate.parse("2026-12-01"), LocalTime.of(19, 0), List.of(c)))
                .isEqualTo(PlanDiffusion.CONTENU_PAR_DEFAUT);
        c.suspendre();
        assertThat(PlanDiffusion.contenuAttendu("P-001", AUJOURDHUI, LocalTime.of(19, 0), List.of(c)))
                .isEqualTo(PlanDiffusion.CONTENU_PAR_DEFAUT);
    }

    @Test
    void enCasDIncoherenceLaPlusAncienneValidationLEmporte() {
        Campagne recente = new Campagne(8L, 1L, "Bbb", new PeriodeCampagne(AUJOURDHUI, AUJOURDHUI),
                List.of(cr("08:00", "10:00")), new Ciblage(Set.of("Tunis"), null, null), StatutCampagne.EN_COURS,
                List.of("P-001"), true, T0.plusSeconds(600));
        Campagne ancienne = new Campagne(9L, 1L, "Aaa", new PeriodeCampagne(AUJOURDHUI, AUJOURDHUI),
                List.of(cr("08:00", "10:00")), new Ciblage(Set.of("Tunis"), null, null), StatutCampagne.EN_COURS,
                List.of("P-001"), true, T0);
        assertThat(PlanDiffusion.contenuAttendu("P-001", AUJOURDHUI, LocalTime.of(9, 0), List.of(recente, ancienne)))
                .isEqualTo("camp-9");
    }
}
