package tn.tukhnanutha.incidents.notification;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.incidents.domaine.AlerteIncident;
import tn.tukhnanutha.incidents.domaine.ConfigurationSla;
import tn.tukhnanutha.incidents.domaine.Incident;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.dto.IncidentDto;

import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class RedactionCourrielTest {

    private static final Instant T0 = Instant.parse("2026-11-04T10:00:00Z");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private static IncidentDto incident() {
        Incident i = Incident.ouvrir("TN-SOU-001", new AlerteIncident(7L, "Batterie < 10 %", "BATTERIE_PCT", Severite.CRITIQUE,
                TypeAlerte.REGLE, StatutAlerte.OUVERTE, "Batterie à 8 %", T0, null), T0, ConfigurationSla.parDefaut());
        ReflectionTestUtils.setField(i, "id", 42L);
        return IncidentDto.depuis(i, T0.plus(Duration.ofMinutes(16)));
    }

    @Test
    void leRappelEstEcritAuVouvoiementEtAffichePorteurPrioriteEtLien() {
        var c = RedactionCourriel.rediger(incident(), NiveauEscalade.RAPPEL, T0.plus(Duration.ofMinutes(10)), TUNIS, "http://localhost:4200/");
        assertThat(c.sujet()).isEqualTo("[Supervision] Rappel — incident INC-0042 (Critique) à acquitter sur TN-SOU-001");
        assertThat(c.corps()).contains("Vous recevez ce rappel car l'incident INC-0042 n'a pas encore été acquitté")
                .contains("Ouvrir l'incident : http://localhost:4200/incidents/42");
    }

    @Test
    void leCorpsDonneLesEcheancesDansLeFuseauDeTunisEtLeDepassement() {
        IncidentDto i = incident();
        var c = RedactionCourriel.rediger(i, NiveauEscalade.ESCALADE_1, T0.plus(Duration.ofMinutes(16)), TUNIS, "http://localhost:4200/");
        assertThat(c.corps())
                .startsWith("Bonjour,")
                .contains("Vous recevez cette escalade en tant que responsable de l'exploitation (TPOT)")
                .contains("Porteur : TN-SOU-001")
                .contains("Priorité : Critique")
                .contains("Statut : Ouvert")
                .contains("Ouvert le : 04/11/2026 à 11:00")                         // 10:00 UTC = 11:00 à Tunis
                .contains("Échéance d'acquittement : 04/11/2026 à 11:15 (dépassée de 1 min)")
                .contains("Échéance de résolution : 04/11/2026 à 15:00 (dans 3 h 44)")
                .contains(" - Batterie à 8 % (Batterie)")
                .contains("Ouvrir l'incident : http://localhost:4200/incidents/42");
        assertThat(c.corps()).doesNotContain("//incidents");
    }

    @Test
    void lEscalade2ParleDeLaDirectionEtLesMessagesDInterfaceSontEnFrancais() {
        IncidentDto i = incident();
        var c = RedactionCourriel.rediger(i, NiveauEscalade.ESCALADE_2, T0.plus(Duration.ofHours(5)), TUNIS, "http://localhost:4200");
        assertThat(c.sujet()).contains("Escalade niveau 2").contains("non résolu");
        assertThat(c.corps()).contains("membre de la Direction").contains("(dépassée de 1 h)");
        assertThat(RedactionCourriel.messageInterface(i, NiveauEscalade.RAPPEL)).startsWith("Rappel : l'incident").contains("Critique");
        assertThat(RedactionCourriel.messageInterface(i, NiveauEscalade.ESCALADE_1)).startsWith("Escalade niveau 1");
        assertThat(RedactionCourriel.messageInterface(i, NiveauEscalade.ESCALADE_2)).startsWith("Escalade niveau 2");
    }

    @Test
    void lesDureesSontLisibles() {
        assertThat(RedactionCourriel.duree(Duration.ofSeconds(20))).isEqualTo("moins d'une minute");
        assertThat(RedactionCourriel.duree(Duration.ofMinutes(45))).isEqualTo("45 min");
        assertThat(RedactionCourriel.duree(Duration.ofMinutes(120))).isEqualTo("2 h");
        assertThat(RedactionCourriel.duree(Duration.ofMinutes(125))).isEqualTo("2 h 05");
    }
}
