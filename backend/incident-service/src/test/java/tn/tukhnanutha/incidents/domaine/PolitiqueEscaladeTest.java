package tn.tukhnanutha.incidents.domaine;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.tukhnanutha.incidents.domaine.Fabrique.*;

class PolitiqueEscaladeTest {

    private static List<NiveauEscalade> a(Incident i, Duration apresT0) {
        return PolitiqueEscalade.aEmettre(i, T0.plus(apresT0));
    }

    @Test
    void lRappelEstAuxDeuxTiersDuDelaiDAcquittement() {
        Incident i = ouvrirCritique(); // 15 min -> rappel à 10 min
        assertThat(PolitiqueEscalade.instantRappel(i)).isEqualTo(T0.plus(Duration.ofMinutes(10)));
        assertThat(a(i, Duration.ofMinutes(9))).isEmpty();
        assertThat(a(i, Duration.ofMinutes(10))).containsExactly(NiveauEscalade.RAPPEL);
    }

    @Test
    void unPalierDejaEnregistreNeLEstPlus() {
        Incident i = ouvrirCritique();
        i.enregistrerEscalade(NiveauEscalade.RAPPEL, T0.plus(Duration.ofMinutes(10)));
        assertThat(a(i, Duration.ofMinutes(12))).isEmpty();
        assertThat(i.paliersEmis()).containsExactly(NiveauEscalade.RAPPEL);
        assertThat(i.getEvenements()).extracting(EvenementIncident::type).contains(TypeEvenement.ESCALADE);
    }

    @Test
    void leDepassementDeLAcquittementDeclencheLEscalade1() {
        Incident i = ouvrirCritique();
        assertThat(a(i, Duration.ofMinutes(15))).containsExactly(NiveauEscalade.RAPPEL); // pile à l'échéance : pas dépassée
        // le rappel non parti est rattrapé avec l'escalade 1, dans le même passage
        assertThat(a(i, Duration.ofMinutes(16))).containsExactly(NiveauEscalade.RAPPEL, NiveauEscalade.ESCALADE_1);
        i.enregistrerEscalade(NiveauEscalade.RAPPEL, T0.plus(Duration.ofMinutes(16)));
        i.enregistrerEscalade(NiveauEscalade.ESCALADE_1, T0.plus(Duration.ofMinutes(16)));
        assertThat(a(i, Duration.ofMinutes(17))).isEmpty();
        assertThat(i.escaladeMax()).isEqualTo(NiveauEscalade.ESCALADE_1);
    }

    @Test
    void unRappelDejaParti_NeRepartPasAvecLEscalade1() {
        Incident i = ouvrirCritique();
        i.enregistrerEscalade(NiveauEscalade.RAPPEL, T0.plus(Duration.ofMinutes(10)));
        assertThat(a(i, Duration.ofMinutes(16))).containsExactly(NiveauEscalade.ESCALADE_1);
    }

    @Test
    void unIncidentAcquitteNeProvoquePlusDeRappelNiDEscalade1() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plus(Duration.ofMinutes(5)));
        assertThat(a(i, Duration.ofMinutes(30))).isEmpty();
    }

    @Test
    void leDepassementDeLaResolutionDeclencheLEscalade2MemeAcquitte() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plus(Duration.ofMinutes(5)));
        assertThat(a(i, Duration.ofHours(4))).isEmpty();
        assertThat(PolitiqueEscalade.aEmettre(i, T0.plus(Duration.ofHours(4)).plusSeconds(1)))
                .containsExactly(NiveauEscalade.ESCALADE_2);
    }

    @Test
    void unIncidentOuvertTresEnRetardEmetLesDeuxEscalades() {
        Incident i = ouvrirCritique();
        assertThat(a(i, Duration.ofHours(5))).containsExactly(NiveauEscalade.RAPPEL, NiveauEscalade.ESCALADE_1, NiveauEscalade.ESCALADE_2);
    }

    @Test
    void unIncidentResoluOuClotureNEscaladePas() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plusSeconds(60));
        i.resoudre("operateur", "Batterie remplacée", T0.plus(Duration.ofHours(5)));
        assertThat(a(i, Duration.ofDays(2))).isEmpty();
    }

    @Test
    void uneReouvertureOuvreUnNouveauCycleDePaliers() {
        Incident i = ouvrirCritique();
        i.enregistrerEscalade(NiveauEscalade.RAPPEL, T0.plus(Duration.ofMinutes(10)));
        i.acquitter("operateur", T0.plusSeconds(660));
        i.resoudre("operateur", "Batterie remplacée", T0.plusSeconds(720));
        Instant retour = T0.plus(Duration.ofHours(1));
        i.accueillir(alerte("BATTERIE_PCT", Severite.CRITIQUE, retour), retour, SLA);
        assertThat(i.getReouvertures()).isEqualTo(1);
        assertThat(i.paliersEmis()).isEmpty(); // le rappel du cycle précédent ne compte plus
        assertThat(PolitiqueEscalade.aEmettre(i, retour.plus(Duration.ofMinutes(10))))
                .containsExactly(NiveauEscalade.RAPPEL);
    }

    @Test
    void lEscaladeMaxIgnoreLeRappelEtGardeLePlusHautNiveau() {
        Incident i = ouvrirCritique();
        assertThat(i.escaladeMax()).isNull();
        i.enregistrerEscalade(NiveauEscalade.RAPPEL, T0.plus(Duration.ofMinutes(10)));
        assertThat(i.escaladeMax()).isNull();
        i.enregistrerEscalade(NiveauEscalade.ESCALADE_2, T0.plus(Duration.ofHours(5)));
        i.enregistrerEscalade(NiveauEscalade.ESCALADE_1, T0.plus(Duration.ofHours(5)));
        assertThat(i.escaladeMax()).isEqualTo(NiveauEscalade.ESCALADE_2);
    }

    @Test
    void uneResolutionProposeeArreteToutesLesEscalades() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        assertThat(a(i, Duration.ofMinutes(20))).isNotEmpty();
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(60)), T0.plusSeconds(60), SLA);
        assertThat(a(i, Duration.ofMinutes(20))).isEmpty();
        assertThat(a(i, Duration.ofHours(6))).isEmpty();
    }
}
