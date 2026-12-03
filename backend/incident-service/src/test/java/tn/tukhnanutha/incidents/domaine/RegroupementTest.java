package tn.tukhnanutha.incidents.domaine;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.tukhnanutha.incidents.domaine.Fabrique.*;

class RegroupementTest {

    @Test
    void sansIncidentUneAlerteActiveEnCree() {
        assertThat(Regroupement.decider(null, alerte("BATTERIE_PCT", Severite.CRITIQUE, T0)))
                .isEqualTo(DecisionRegroupement.CREER);
    }

    @Test
    void sansIncidentUneAlerteDejaResolueEstIgnoree() {
        AlerteIncident resolue = avecStatut(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0), StatutAlerte.RESOLUE, T0);
        assertThat(Regroupement.decider(null, resolue)).isEqualTo(DecisionRegroupement.IGNORER);
    }

    @Test
    void toutIncidentNonResoluAccueilleLesAlertesSansLimiteDeDuree() {
        Incident i = ouvrirCritique();
        // bien plus de 10 minutes plus tard : toujours le même incident
        AlerteIncident tardive = alerte("ECRAN_ACTIF", Severite.MAJEURE, T0.plus(Duration.ofHours(3)));
        assertThat(Regroupement.decider(i, tardive)).isEqualTo(DecisionRegroupement.RATTACHER);
        i.acquitter("operateur", T0.plusSeconds(60));
        assertThat(Regroupement.decider(i, tardive)).isEqualTo(DecisionRegroupement.RATTACHER);
        i.suivreIntervention(1L, "technicien", StatutIntervention.PLANIFIEE, "operateur", T0.plusSeconds(90));
        assertThat(Regroupement.decider(i, tardive)).isEqualTo(DecisionRegroupement.RATTACHER);
    }

    @Test
    void unIncidentResoluEstRouvertParUneAlerteActive() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plusSeconds(60));
        i.resoudre("operateur", "Batterie remplacée", T0.plusSeconds(120));
        assertThat(Regroupement.decider(i, alerte("BATTERIE_PCT", Severite.CRITIQUE, T0.plusSeconds(300))))
                .isEqualTo(DecisionRegroupement.ROUVRIR);
    }

    @Test
    void uneAlerteDejaConnueNeRouvreJamais() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.acquitter("operateur", T0.plusSeconds(60));
        i.resoudre("operateur", "Batterie remplacée", T0.plusSeconds(120));
        assertThat(Regroupement.decider(i, a)).isEqualTo(DecisionRegroupement.RATTACHER);
    }

    @Test
    void apresLaClotureUneAlerteActiveOuvreUnNouvelIncident() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plusSeconds(60));
        i.resoudre("operateur", "Batterie remplacée", T0.plusSeconds(120));
        i.cloturer(Duration.ofHours(24), T0.plus(Duration.ofDays(2)));
        assertThat(Regroupement.decider(i, alerte("BATTERIE_PCT", Severite.CRITIQUE, T0.plus(Duration.ofDays(3)))))
                .isEqualTo(DecisionRegroupement.CREER);
        AlerteIncident resolue = avecStatut(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0), StatutAlerte.RESOLUE, T0);
        assertThat(Regroupement.decider(i, resolue)).isEqualTo(DecisionRegroupement.IGNORER);
    }
}
