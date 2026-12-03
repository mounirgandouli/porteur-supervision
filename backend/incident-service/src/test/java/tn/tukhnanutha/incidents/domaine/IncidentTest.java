package tn.tukhnanutha.incidents.domaine;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.tukhnanutha.incidents.domaine.Fabrique.*;

class IncidentTest {

    // ---------------------------------------------------------------- ouverture et priorité

    @Test
    void lesSeveritesDonnentLesPriorites() {
        assertThat(ouvrirSur(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0)).getPriorite()).isEqualTo(Priorite.CRITIQUE);
        assertThat(ouvrirSur(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0)).getPriorite()).isEqualTo(Priorite.HAUTE);
        assertThat(ouvrirSur(alerte("DEBIT_MBPS", Severite.MINEURE, T0)).getPriorite()).isEqualTo(Priorite.MOYENNE);
        assertThat(ouvrirSur(preventive("BATTERIE_PCT", T0)).getPriorite()).isEqualTo(Priorite.BASSE);
    }

    @Test
    void ouvertureCalculeLesEcheancesDeLaPriorite() {
        Incident i = ouvrirCritique();
        assertThat(i.getStatut()).isEqualTo(StatutIncident.OUVERT);
        assertThat(i.getDebutSla()).isEqualTo(T0);
        assertThat(i.getEcheanceAcquittement()).isEqualTo(T0.plus(Duration.ofMinutes(15)));
        assertThat(i.getEcheanceResolution()).isEqualTo(T0.plus(Duration.ofHours(4)));
        assertThat(i.getEvenements()).extracting(EvenementIncident::type).containsExactly(TypeEvenement.OUVERTURE);
    }

    @Test
    void uneAlerteDejaResolueNeOuvrePasUnIncident() {
        AlerteIncident resolue = avecStatut(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0), StatutAlerte.RESOLUE, T0);
        assertThatThrownBy(() -> ouvrirSur(resolue)).isInstanceOf(OperationRefuseeException.class);
    }

    @Test
    void laPrioriteMonteMaisNeBaisseJamais() {
        Incident i = ouvrirSur(alerte("DEBIT_MBPS", Severite.MINEURE, T0));
        i.accueillir(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0.plusSeconds(60)), T0.plusSeconds(60), SLA);
        assertThat(i.getPriorite()).isEqualTo(Priorite.HAUTE);
        i.accueillir(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0.plusSeconds(120)), T0.plusSeconds(120), SLA);
        assertThat(i.getPriorite()).isEqualTo(Priorite.CRITIQUE);
        i.accueillir(alerte("HORS_LIGNE", Severite.MINEURE, T0.plusSeconds(180)), T0.plusSeconds(180), SLA);
        assertThat(i.getPriorite()).isEqualTo(Priorite.CRITIQUE);
    }

    @Test
    void laHausseRecalculeLesEcheancesDepuisLeDebutSansLeBouger() {
        Incident i = ouvrirSur(alerte("DEBIT_MBPS", Severite.MINEURE, T0)); // Moyenne : 2 h / 24 h
        assertThat(i.getEcheanceAcquittement()).isEqualTo(T0.plus(Duration.ofHours(2)));
        i.accueillir(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0.plusSeconds(300)), T0.plusSeconds(300), SLA);
        assertThat(i.getDebutSla()).isEqualTo(T0);
        assertThat(i.getEcheanceAcquittement()).isEqualTo(T0.plus(Duration.ofMinutes(15)));
        assertThat(i.getEcheanceResolution()).isEqualTo(T0.plus(Duration.ofHours(4)));
        assertThat(i.getEvenements()).extracting(EvenementIncident::type).contains(TypeEvenement.PRIORITE_RELEVEE);
    }

    @Test
    void unEvenementRecuAvecTropDeRetardDemarreLeSlaALaReception() {
        AlerteIncident vieille = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Instant recu = T0.plus(Duration.ofHours(3));
        Incident i = Incident.ouvrir("TN-SOU-001", vieille, recu, SLA);
        assertThat(i.getDebutSla()).isEqualTo(recu);
        Incident dansLaTolerance = Incident.ouvrir("TN-SOU-001", alerte("BATTERIE_PCT", Severite.CRITIQUE, T0),
                T0.plus(Duration.ofMinutes(10)), SLA);
        assertThat(dansLaTolerance.getDebutSla()).isEqualTo(T0);
    }

    // ---------------------------------------------------------------- alertes préventives

    @Test
    void uneAlertePreventiveNeChangePasLaPrioriteDunIncidentReel() {
        Incident i = ouvrirSur(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0));
        i.accueillir(preventive("BATTERIE_PCT", T0.plusSeconds(30)), T0.plusSeconds(30), SLA);
        assertThat(i.getPriorite()).isEqualTo(Priorite.HAUTE);
        assertThat(i.getAlertes()).hasSize(2);
    }

    @Test
    void uneAlerteReelleDuMemeDomaineRemplaceLaPreventive() {
        AlerteIncident prev = preventive("BATTERIE_PCT", T0);
        Incident i = ouvrirSur(prev);
        assertThat(i.getPriorite()).isEqualTo(Priorite.BASSE);
        AlerteIncident reelle = alerte("BATTERIE_PCT", Severite.MAJEURE, T0.plus(Duration.ofHours(1)));
        i.accueillir(reelle, T0.plus(Duration.ofHours(1)), SLA);

        assertThat(prev.getRemplaceeParAlerteId()).isEqualTo(reelle.getAlerteId());
        assertThat(i.getPriorite()).isEqualTo(Priorite.HAUTE);
        // le compte à rebours repart de l'alerte réelle
        assertThat(i.getDebutSla()).isEqualTo(T0.plus(Duration.ofHours(1)));
        assertThat(i.getEcheanceAcquittement()).isEqualTo(T0.plus(Duration.ofHours(1)).plus(Duration.ofMinutes(30)));
    }

    @Test
    void uneAlerteReelleDunAutreDomaineLaisseLaPreventive() {
        AlerteIncident prev = preventive("BATTERIE_PCT", T0);
        Incident i = ouvrirSur(prev);
        i.accueillir(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0.plusSeconds(10)), T0.plusSeconds(10), SLA);
        assertThat(prev.estRemplacee()).isFalse();
    }

    // ---------------------------------------------------------------- acquittement et SLA

    @Test
    void acquitterDansLesDelaisRespecteLeSla() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plus(Duration.ofMinutes(10)));
        assertThat(i.getStatut()).isEqualTo(StatutIncident.ACQUITTE);
        assertThat(i.getAcquittePar()).isEqualTo("operateur");
        assertThat(i.slaAcquittementRespecte(T0.plus(Duration.ofHours(1)))).isTrue();
    }

    @Test
    void acquitterApresLEcheanceManqueLeSla() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plus(Duration.ofMinutes(16)));
        assertThat(i.isAcquittementManque()).isTrue();
        assertThat(i.slaAcquittementRespecte(T0.plus(Duration.ofHours(1)))).isFalse();
    }

    @Test
    void ondoitPasAcquitterDeuxFois() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plusSeconds(60));
        assertThatThrownBy(() -> i.acquitter("operateur", T0.plusSeconds(120)))
                .isInstanceOf(OperationRefuseeException.class);
    }

    @Test
    void lesRestantsDecomptentEnTempsReel() {
        Incident i = ouvrirCritique();
        assertThat(i.restantAcquittementSecondes(T0.plus(Duration.ofMinutes(5)))).isEqualTo(600);
        assertThat(i.restantAcquittementSecondes(T0.plus(Duration.ofMinutes(20)))).isEqualTo(-300);
        assertThat(i.restantResolutionSecondes(T0)).isEqualTo(4 * 3600);
        assertThat(i.slaAcquittementRespecte(T0.plus(Duration.ofMinutes(10)))).isNull();
        assertThat(i.slaAcquittementRespecte(T0.plus(Duration.ofMinutes(16)))).isFalse();
        i.acquitter("operateur", T0.plus(Duration.ofMinutes(20)));
        assertThat(i.restantAcquittementSecondes(T0.plus(Duration.ofMinutes(21)))).isNull();
    }

    // ---------------------------------------------------------------- interventions et résolution

    @Test
    void uneInterventionPasseLIncidentEnInterventionEtLAcquitte() {
        Incident i = ouvrirCritique();
        i.suivreIntervention(7L, "technicien", StatutIntervention.PLANIFIEE, "operateur", T0.plusSeconds(120));
        assertThat(i.getStatut()).isEqualTo(StatutIncident.EN_INTERVENTION);
        assertThat(i.getAcquitteLe()).isEqualTo(T0.plusSeconds(120));
        assertThat(i.getAcquittePar()).isEqualTo("operateur");
        assertThat(i.getInterventions()).hasSize(1);
    }

    @Test
    void annulerLaDerniereInterventionRamenaALAcquittement() {
        Incident i = ouvrirCritique();
        i.suivreIntervention(7L, "technicien", StatutIntervention.PLANIFIEE, "operateur", T0.plusSeconds(60));
        i.suivreIntervention(7L, "technicien", StatutIntervention.ANNULEE, "operateur", T0.plusSeconds(120));
        assertThat(i.getStatut()).isEqualTo(StatutIncident.ACQUITTE);
    }

    @Test
    void laResolutionEstProposeeQuandInterventionTermineeEtAlertesResolues() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.suivreIntervention(7L, "technicien", StatutIntervention.EN_COURS, "operateur", T0.plusSeconds(60));
        // intervention terminée mais alerte encore active : pas de proposition
        i.suivreIntervention(7L, "technicien", StatutIntervention.TERMINEE, "technicien", T0.plusSeconds(600));
        assertThat(i.isResolutionProposee()).isFalse();
        // l'alerte se résout : la proposition apparaît
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(700)), T0.plusSeconds(700), SLA);
        assertThat(i.isResolutionProposee()).isTrue();
        assertThat(i.getStatut()).isEqualTo(StatutIncident.EN_INTERVENTION);
        assertThat(i.getEvenements()).extracting(EvenementIncident::type).contains(TypeEvenement.RESOLUTION_PROPOSEE);
    }

    @Test
    void pasDePropositionTantQuUneInterventionEstOuverte() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.suivreIntervention(7L, "technicien", StatutIntervention.EN_COURS, "operateur", T0.plusSeconds(60));
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(90)), T0.plusSeconds(90), SLA);
        assertThat(i.isResolutionProposee()).isFalse();
    }

    @Test
    void laResolutionEstProposeeMemeSansAcquittement() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(90)), T0.plusSeconds(90), SLA);
        assertThat(i.getStatut()).isEqualTo(StatutIncident.OUVERT);
        assertThat(i.isResolutionProposee()).isTrue();
        assertThat(i.getEvenements()).extracting(EvenementIncident::detail)
                .anyMatch(d -> d.contains("Résolution proposée : toutes les alertes sont résolues"));
    }

    @Test
    void unIncidentOuvertSeResoutSansAcquittementQuandLaResolutionEstProposee() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a); // acquittement attendu avant T0 + 15 min
        assertThatThrownBy(() -> i.resoudre("operateur", "Constat sur site", T0.plusSeconds(30)))
                .isInstanceOf(OperationRefuseeException.class).hasMessageContaining("toutes ses alertes sont résolues");

        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(60)), T0.plusSeconds(60), SLA);
        i.resoudre("operateur", "Constat sur site", T0.plus(Duration.ofMinutes(20)));

        assertThat(i.getStatut()).isEqualTo(StatutIncident.RESOLU);
        assertThat(i.getAcquitteLe()).isNull();
        assertThat(i.isAcquittementManque()).as("l'acquittement jamais fait après son échéance reste manqué").isTrue();
        assertThat(i.isResolutionProposee()).isFalse();
    }

    @Test
    void uneAlerteQuiRevientRetireLaPropositionEtRelanceLesEscalades() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(60)), T0.plusSeconds(60), SLA);
        assertThat(PolitiqueEscalade.aEmettre(i, T0.plus(Duration.ofHours(5)))).isEmpty();

        i.accueillir(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0.plusSeconds(120)), T0.plusSeconds(120), SLA);
        assertThat(i.isResolutionProposee()).isFalse();
        assertThat(PolitiqueEscalade.aEmettre(i, T0.plus(Duration.ofHours(5)))).isNotEmpty();
    }

    @Test
    void sansInterventionLesAlertesResoluesSuffisentApresAcquittement() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.acquitter("operateur", T0.plusSeconds(60));
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(90)), T0.plusSeconds(90), SLA);
        assertThat(i.isResolutionProposee()).isTrue();
    }

    @Test
    void uneInterventionApresResolutionEstIgnoree() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plusSeconds(60));
        i.resoudre("operateur", "Batterie remplacée sur site", T0.plusSeconds(120));
        assertThat(i.suivreIntervention(9L, "technicien", StatutIntervention.PLANIFIEE, "operateur", T0.plusSeconds(200)))
                .isFalse();
        assertThat(i.getInterventions()).isEmpty();
    }

    @Test
    void resoudreExigeUnStatutEtUnCommentaire() {
        Incident i = ouvrirCritique();
        assertThatThrownBy(() -> i.resoudre("operateur", "Batterie remplacée", T0.plusSeconds(60)))
                .isInstanceOf(OperationRefuseeException.class); // pas encore acquitté
        i.acquitter("operateur", T0.plusSeconds(60));
        assertThatThrownBy(() -> i.resoudre("operateur", "court", T0.plusSeconds(90)))
                .isInstanceOf(OperationRefuseeException.class)
                .hasMessageContaining("10 caractères");
        i.resoudre("operateur", "Batterie remplacée", T0.plusSeconds(120));
        assertThat(i.getStatut()).isEqualTo(StatutIncident.RESOLU);
        assertThat(i.slaResolutionRespecte(T0.plusSeconds(200))).isTrue();
        assertThat(i.restantResolutionSecondes(T0.plusSeconds(200))).isNull();
    }

    @Test
    void resoudreApresLEcheanceManqueLeSla() {
        Incident i = ouvrirCritique();
        i.acquitter("operateur", T0.plusSeconds(60));
        i.resoudre("operateur", "Batterie remplacée", T0.plus(Duration.ofHours(5)));
        assertThat(i.isResolutionManquee()).isTrue();
        assertThat(i.slaResolutionRespecte(T0.plus(Duration.ofHours(6)))).isFalse();
    }

    // ---------------------------------------------------------------- clôture et réouverture

    private Incident resolu(AlerteIncident a, Instant resoluLe) {
        Incident i = ouvrirSur(a);
        i.acquitter("operateur", T0.plusSeconds(60));
        i.resoudre("operateur", "Batterie remplacée", resoluLe);
        return i;
    }

    @Test
    void clotureAutomatiqueApres24HeuresSeulement() {
        Incident i = resolu(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0), T0.plusSeconds(600));
        Duration vingtQuatreHeures = Duration.ofHours(24);
        assertThat(i.cloturer(vingtQuatreHeures, T0.plusSeconds(600).plus(Duration.ofHours(23)))).isFalse();
        assertThat(i.getStatut()).isEqualTo(StatutIncident.RESOLU);
        assertThat(i.cloturer(vingtQuatreHeures, T0.plusSeconds(600).plus(vingtQuatreHeures))).isTrue();
        assertThat(i.getStatut()).isEqualTo(StatutIncident.CLOTURE);
        assertThat(i.cloturer(vingtQuatreHeures, T0.plus(Duration.ofDays(5)))).isFalse(); // déjà clôturé
    }

    @Test
    void uneNouvelleAlerteRouvreLIncidentResoluAvecUnCompteAReboursComplet() {
        Incident i = resolu(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0), T0.plus(Duration.ofHours(5))); // résolution en retard
        assertThat(i.isResolutionManquee()).isTrue();
        Instant retour = T0.plus(Duration.ofHours(6));

        Incident.Accueil resultat = i.accueillir(alerte("BATTERIE_PCT", Severite.CRITIQUE, retour), retour, SLA);

        assertThat(resultat).isEqualTo(Incident.Accueil.ROUVERT);
        assertThat(i.getStatut()).isEqualTo(StatutIncident.OUVERT);
        assertThat(i.getReouvertures()).isEqualTo(1);
        assertThat(i.getDebutSla()).isEqualTo(retour);
        assertThat(i.getEcheanceAcquittement()).isEqualTo(retour.plus(Duration.ofMinutes(15)));
        assertThat(i.getEcheanceResolution()).isEqualTo(retour.plus(Duration.ofHours(4)));
        assertThat(i.getAcquitteLe()).isNull();
        assertThat(i.getResoluLe()).isNull();
        // l'ancien dépassement reste acquis
        assertThat(i.slaResolutionRespecte(retour.plusSeconds(1))).isFalse();
    }

    @Test
    void unRejeuDUneAncienneAlerteNeRouvrePasLIncident() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = resolu(a, T0.plusSeconds(600));
        Incident.Accueil resultat = i.accueillir(a, T0.plusSeconds(900), SLA); // même numéro d'alerte, encore « OUVERTE »
        assertThat(resultat).isEqualTo(Incident.Accueil.MISE_A_JOUR);
        assertThat(i.getStatut()).isEqualTo(StatutIncident.RESOLU);
        assertThat(i.getReouvertures()).isZero();
    }

    @Test
    void uneAlerteDejaResolueNeRouvrePasUnIncidentResolu() {
        Incident i = resolu(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0), T0.plusSeconds(600));
        AlerteIncident terminee = avecStatut(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0), StatutAlerte.RESOLUE, T0);
        assertThat(i.accueillir(terminee, T0.plusSeconds(900), SLA)).isEqualTo(Incident.Accueil.RATTACHEE);
        assertThat(i.getStatut()).isEqualTo(StatutIncident.RESOLU);
    }

    @Test
    void unIncidentClotureRefuseToutesLesAlertes() {
        Incident i = resolu(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0), T0.plusSeconds(600));
        i.cloturer(Duration.ofHours(24), T0.plus(Duration.ofDays(2)));
        assertThatThrownBy(() -> i.accueillir(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0), T0, SLA))
                .isInstanceOf(OperationRefuseeException.class);
    }

    @Test
    void unStatutDAlerteNeRevientJamaisEnArriere() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(60)), T0.plusSeconds(60), SLA);
        i.accueillir(avecStatut(a, StatutAlerte.OUVERTE, null), T0.plusSeconds(70), SLA); // message en retard
        assertThat(i.getAlertes().get(0).getStatut()).isEqualTo(StatutAlerte.RESOLUE);
    }

    @Test
    void uneAlerteAnterieureALaResolutionNeRouvrePasLIncident() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.acquitter("operateur", T0.plusSeconds(30));
        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(60)), T0.plusSeconds(60), SLA);
        i.resoudre("operateur", "Batterie remplacée sur site", T0.plusSeconds(120));

        // événement ancien rejoué (alerte ouverte avant la résolution, inconnue de l'incident) : aucune réouverture
        Incident.Accueil resultat = i.accueillir(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0.plusSeconds(90)),
                T0.plusSeconds(600), SLA);
        assertThat(resultat).isEqualTo(Incident.Accueil.RATTACHEE);
        assertThat(i.getStatut()).isEqualTo(StatutIncident.RESOLU);
        assertThat(i.getReouvertures()).isZero();

        // une alerte réellement postérieure rouvre toujours
        assertThat(i.accueillir(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0.plusSeconds(300)), T0.plusSeconds(300), SLA))
                .isEqualTo(Incident.Accueil.ROUVERT);
    }

    @Test
    void lEscaladeAfficheeEstCelleDuCycleEnCours() {
        AlerteIncident a = alerte("BATTERIE_PCT", Severite.CRITIQUE, T0);
        Incident i = ouvrirSur(a);
        i.enregistrerEscalade(NiveauEscalade.ESCALADE_1, T0.plusSeconds(1000));
        i.enregistrerEscalade(NiveauEscalade.ESCALADE_2, T0.plusSeconds(20000));
        assertThat(i.escaladeDuCycle()).isEqualTo(NiveauEscalade.ESCALADE_2);

        i.accueillir(avecStatut(a, StatutAlerte.RESOLUE, T0.plusSeconds(20100)), T0.plusSeconds(20100), SLA);
        i.resoudre("operateur", "Batterie remplacée sur site", T0.plusSeconds(20200));
        i.accueillir(alerte("ECRAN_ACTIF", Severite.MAJEURE, T0.plusSeconds(30000)), T0.plusSeconds(30000), SLA); // réouverture
        assertThat(i.getReouvertures()).isEqualTo(1);
        assertThat(i.escaladeDuCycle()).as("rien d'escaladé dans le nouveau cycle").isNull();
        assertThat(i.escaladeMax()).as("l'historique reste disponible pour les indicateurs").isEqualTo(NiveauEscalade.ESCALADE_2);

        i.enregistrerEscalade(NiveauEscalade.ESCALADE_1, T0.plusSeconds(31000));
        assertThat(i.escaladeDuCycle()).isEqualTo(NiveauEscalade.ESCALADE_1);
    }
}
