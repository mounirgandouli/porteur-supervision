package tn.tukhnanutha.campagnes.domaine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CreneauEtCiblageTest {

    private static Creneau c(String d, String f) {
        return new Creneau(LocalTime.parse(d), LocalTime.parse(f));
    }

    @Test
    void creneauContientSaPlageDebutInclusFinExclue() {
        Creneau cr = c("18:00", "20:00");
        assertThat(cr.contient(LocalTime.of(18, 0))).isTrue();
        assertThat(cr.contient(LocalTime.of(19, 59))).isTrue();
        assertThat(cr.contient(LocalTime.of(20, 0))).isFalse();
        assertThat(cr.contient(LocalTime.of(17, 59))).isFalse();
        assertThat(cr.dureeMinutes()).isEqualTo(120);
    }

    @Test
    void creneauQuiFranchitMinuit() {
        Creneau cr = c("22:00", "02:00");
        assertThat(cr.franchitMinuit()).isTrue();
        assertThat(cr.dureeMinutes()).isEqualTo(240);
        assertThat(cr.contient(LocalTime.of(23, 30))).isTrue();
        assertThat(cr.contient(LocalTime.of(1, 59))).isTrue();
        assertThat(cr.contient(LocalTime.of(2, 0))).isFalse();
        assertThat(cr.contient(LocalTime.NOON)).isFalse();
    }

    @Test
    void chevauchementEtContiguite() {
        assertThat(c("18:00", "20:00").chevauche(c("19:59", "21:00"))).isTrue();
        assertThat(c("18:00", "20:00").chevauche(c("20:00", "21:00"))).isFalse();
        assertThat(c("22:00", "02:00").chevauche(c("01:00", "03:00"))).isTrue();
        assertThat(c("22:00", "02:00").chevauche(c("02:00", "04:00"))).isFalse();
        assertThat(c("22:00", "02:00").chevauche(c("21:00", "22:30"))).isTrue();
        assertThat(c("22:00", "00:00").chevauche(c("00:00", "01:00"))).isFalse();
    }

    @Test
    void creneauxInvalides() {
        assertThatThrownBy(() -> c("10:00", "10:00")).isInstanceOf(DonneesInvalidesException.class);
        assertThatThrownBy(() -> c("10:00", "10:10")).isInstanceOf(DonneesInvalidesException.class)
                .hasMessageContaining("15 minutes");
        assertThatThrownBy(() -> new Creneau(null, LocalTime.NOON)).isInstanceOf(DonneesInvalidesException.class);
    }

    @Test
    void periodeBornesIncluses() {
        PeriodeCampagne p = new PeriodeCampagne(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 20));
        assertThat(p.contient(LocalDate.of(2026, 11, 10))).isTrue();
        assertThat(p.contient(LocalDate.of(2026, 11, 20))).isTrue();
        assertThat(p.contient(LocalDate.of(2026, 11, 21))).isFalse();
        assertThat(p.jours()).isEqualTo(11);
        assertThat(p.chevauche(new PeriodeCampagne(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 25)))).isTrue();
        assertThat(p.chevauche(new PeriodeCampagne(LocalDate.of(2026, 11, 21), LocalDate.of(2026, 11, 25)))).isFalse();
        assertThatThrownBy(() -> new PeriodeCampagne(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 9)))
                .isInstanceOf(DonneesInvalidesException.class);
        assertThatThrownBy(() -> new PeriodeCampagne(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 2)))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("366");
    }

    private static final List<EcranParc> REGISTRE = List.of(
            new EcranParc("P-001", "Tunis", TypePorteur.A, "EN_SERVICE"),
            new EcranParc("P-002", "Tunis", TypePorteur.D, "EN_SERVICE"),
            new EcranParc("P-003", "Sfax", TypePorteur.B, "EN_SERVICE"),
            new EcranParc("P-004", "Sousse", TypePorteur.C, "PLANIFIE"),
            new EcranParc("P-005", "Tunis", TypePorteur.C, "RETIRE"),
            new EcranParc("P-006", "Sousse", TypePorteur.A, "EN_MAINTENANCE"));

    @Test
    void ciblageEstUneUnionSansTypeDNiRetire() {
        Ciblage villes = new Ciblage(Set.of("tunis"), null, null);
        assertThat(villes.resoudre(REGISTRE)).extracting(EcranParc::code).containsExactly("P-001");

        Ciblage union = new Ciblage(Set.of("Sfax"), Set.of(TypePorteur.C), Set.of("p-006"));
        assertThat(union.resoudre(REGISTRE)).extracting(EcranParc::code).containsExactly("P-003", "P-004", "P-006");

        Ciblage listeAvecD = new Ciblage(null, null, Set.of("P-002", "P-005"));
        assertThat(listeAvecD.resoudre(REGISTRE)).isEmpty();
    }

    @Test
    void ciblageRefuseLeTypeD() {
        assertThatThrownBy(() -> new Ciblage(null, Set.of(TypePorteur.D), null))
                .isInstanceOf(DonneesInvalidesException.class).hasMessageContaining("type D");
        assertThat(new Ciblage(Set.of(" "), null, Set.of("")).vide()).isTrue();
    }
}
