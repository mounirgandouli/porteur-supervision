package tn.tukhnanutha.incidents.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.domaine.Incident;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.domaine.Priorite;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.StatutIncident;
import tn.tukhnanutha.incidents.domaine.StatutIntervention;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.kafka.AlerteRecue;
import tn.tukhnanutha.incidents.kafka.InterventionRecue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(ConfigTestIncidents.class)
class IncidentServiceTest {

    private static final AtomicLong SEQUENCE = new AtomicLong(1000);

    @Autowired IncidentService service;
    @Autowired IncidentRepository incidents;
    @Autowired HorlogeReglable horloge;
    @Autowired ConfigTestIncidents.PublicateurMemoire publicateur;
    @Autowired TransactionTemplate transaction;

    @BeforeEach
    void remettreAZero() {
        incidents.deleteAll();
        publicateur.publies.clear();
        horloge.regler(ConfigTestIncidents.DEPART);
    }

    private AlerteRecue ouverte(String porteur, String metrique, Severite severite) {
        return new AlerteRecue(SEQUENCE.incrementAndGet(), porteur, "Règle " + metrique, metrique, severite,
                StatutAlerte.OUVERTE, "Alerte " + metrique, horloge.instant(), null, TypeAlerte.REGLE);
    }

    private AlerteRecue preventive(String porteur, String metrique) {
        return new AlerteRecue(SEQUENCE.incrementAndGet(), porteur, "Prédiction", metrique, Severite.MINEURE,
                StatutAlerte.OUVERTE, "Prévision " + metrique, horloge.instant(), null, TypeAlerte.PREDICTION);
    }

    private static AlerteRecue resolue(AlerteRecue a, Instant quand) {
        return new AlerteRecue(a.id(), a.porteurCode(), a.regleNom(), a.metrique(), a.severite(), StatutAlerte.RESOLUE,
                a.message(), a.ouverteAt(), quand, a.type());
    }

    private Incident charger(Long id) {
        return incidents.findById(id).orElseThrow();
    }

    // ---------------------------------------------------------------- regroupement

    @Test
    void uneAlerteCritiqueOuvreUnIncidentAvecSesEcheancesEtLePublie() {
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));

        assertThat(publicateur.publies).hasSize(1);
        IncidentDto dto = publicateur.dernier();
        assertThat(dto.numero()).matches("INC-\\d{4,}");
        assertThat(dto.statut()).isEqualTo(StatutIncident.OUVERT);
        assertThat(dto.priorite()).isEqualTo(Priorite.CRITIQUE);
        assertThat(dto.echeanceAcquittement()).isEqualTo(ConfigTestIncidents.DEPART.plus(Duration.ofMinutes(15)));
        assertThat(dto.echeanceResolution()).isEqualTo(ConfigTestIncidents.DEPART.plus(Duration.ofHours(4)));
        assertThat(dto.restantAcquittementS()).isEqualTo(900);
        assertThat(dto.metriques()).containsExactly("BATTERIE_PCT");
        assertThat(incidents.count()).isEqualTo(1);
    }

    @Test
    void lesAlertesDUnMemePorteurSontRegroupeesSansLimiteDeDuree() {
        service.traiterAlerte(ouverte("TN-SOU-001", "DEBIT_MBPS", Severite.MINEURE));
        horloge.avancer(Duration.ofHours(3));
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));

        assertThat(incidents.count()).isEqualTo(1);
        IncidentDto dto = publicateur.dernier();
        assertThat(dto.alertes()).hasSize(2);
        assertThat(dto.priorite()).isEqualTo(Priorite.CRITIQUE);
        assertThat(dto.metriques()).containsExactlyInAnyOrder("DEBIT_MBPS", "BATTERIE_PCT");
        assertThat(publicateur.publies).hasSize(2);
    }

    @Test
    void deuxPorteursDonnentDeuxIncidents() {
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));
        service.traiterAlerte(ouverte("TN-SFX-001", "BATTERIE_PCT", Severite.CRITIQUE));
        assertThat(incidents.count()).isEqualTo(2);
        assertThat(publicateur.publies.stream().map(IncidentDto::numero).distinct()).hasSize(2);
    }

    @Test
    void unRejeuNeCreeNiDoublonNiPublication() {
        AlerteRecue a = ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE);
        service.traiterAlerte(a);
        service.traiterAlerte(a);
        service.traiterAlerte(a);
        assertThat(incidents.count()).isEqualTo(1);
        assertThat(publicateur.publies).hasSize(1);
        assertThat(publicateur.dernier().alertes()).hasSize(1);
    }

    @Test
    void uneAlerteDejaResolueSansIncidentEstIgnoree() {
        AlerteRecue a = ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE);
        service.traiterAlerte(resolue(a, horloge.instant()));
        assertThat(incidents.count()).isZero();
        assertThat(publicateur.publies).isEmpty();
    }

    @Test
    void uneAlerteSansIdentifiantOuSansPorteurEstIgnoree() {
        service.traiterAlerte(new AlerteRecue(null, "TN-SOU-001", "R", "BATTERIE_PCT", Severite.CRITIQUE,
                StatutAlerte.OUVERTE, "m", horloge.instant(), null, TypeAlerte.REGLE));
        service.traiterAlerte(new AlerteRecue(5000L, " ", "R", "BATTERIE_PCT", Severite.CRITIQUE,
                StatutAlerte.OUVERTE, "m", horloge.instant(), null, TypeAlerte.REGLE));
        service.traiterAlerte(null);
        assertThat(incidents.count()).isZero();
    }

    @Test
    void laResolutionDUneAlerteAncienneNeTouchePasLIncidentRecent() {
        // INC-A (alerte A) résolu puis clôturé, puis INC-B ; un rejeu tardif de A ne doit rien casser
        AlerteRecue a = ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE);
        service.traiterAlerte(a);
        Long idA = publicateur.dernier().id();
        transaction.executeWithoutResult(s -> {
            Incident i = charger(idA);
            i.acquitter("operateur", horloge.instant());
            i.resoudre("operateur", "Batterie remplacée sur site", horloge.instant().plusSeconds(60));
            incidents.save(i);
        });
        horloge.avancer(Duration.ofHours(25));
        assertThat(service.cloturerEchus()).isEqualTo(1);

        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));
        assertThat(incidents.count()).isEqualTo(2);

        service.traiterAlerte(resolue(a, horloge.instant())); // appartient à l'incident clôturé : ignorée
        assertThat(incidents.count()).isEqualTo(2);
        assertThat(incidents.findFirstByPorteurCodeOrderByIdDesc("TN-SOU-001").orElseThrow().getStatut())
                .isEqualTo(StatutIncident.OUVERT);
    }

    // ---------------------------------------------------------------- préventives

    @Test
    void uneAlertePreventiveSeuleOuvreUnIncidentDePrioriteBasse() {
        service.traiterAlerte(preventive("TN-SOU-001", "BATTERIE_PCT"));
        assertThat(publicateur.dernier().priorite()).isEqualTo(Priorite.BASSE);
        assertThat(publicateur.dernier().echeanceAcquittement()).isEqualTo(ConfigTestIncidents.DEPART.plus(Duration.ofHours(8)));
    }

    @Test
    void uneAlerteReelleRemplaceLaPreventiveEtLeveLaPriorite() {
        service.traiterAlerte(preventive("TN-SOU-001", "BATTERIE_PCT"));
        horloge.avancer(Duration.ofHours(1));
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.MAJEURE));
        IncidentDto dto = publicateur.dernier();
        assertThat(dto.priorite()).isEqualTo(Priorite.HAUTE);
        assertThat(dto.alertes()).anyMatch(a -> a.type() == TypeAlerte.PREDICTION && a.remplaceeParAlerteId() != null);
        assertThat(dto.debutSla()).isEqualTo(horloge.instant());
    }

    // ---------------------------------------------------------------- interventions

    @Test
    void uneInterventionLieePasseEnInterventionPuisProposeLaResolution() {
        AlerteRecue a = ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE);
        service.traiterAlerte(a);
        Long id = publicateur.dernier().id();

        service.traiterIntervention(new InterventionRecue(7L, "TN-SOU-001", id, "technicien", StatutIntervention.PLANIFIEE, "operateur"));
        assertThat(publicateur.dernier().statut()).isEqualTo(StatutIncident.EN_INTERVENTION);
        assertThat(publicateur.dernier().acquittePar()).isEqualTo("operateur");
        assertThat(publicateur.dernier().techniciens()).containsExactly("technicien");

        service.traiterIntervention(new InterventionRecue(7L, "TN-SOU-001", id, "technicien", StatutIntervention.TERMINEE, "operateur"));
        assertThat(publicateur.dernier().resolutionProposee()).isFalse(); // l'alerte est encore active

        service.traiterAlerte(resolue(a, horloge.instant()));
        assertThat(publicateur.dernier().resolutionProposee()).isTrue();
        assertThat(publicateur.dernier().statut()).isEqualTo(StatutIncident.EN_INTERVENTION);
    }

    @Test
    void uneInterventionSansIncidentOuVersUnIncidentInconnuEstIgnoree() {
        service.traiterIntervention(new InterventionRecue(8L, "TN-SOU-001", null, "technicien", StatutIntervention.PLANIFIEE, "operateur"));
        service.traiterIntervention(new InterventionRecue(9L, "TN-SOU-001", 987654L, "technicien", StatutIntervention.PLANIFIEE, "operateur"));
        assertThat(publicateur.publies).isEmpty();
    }

    // ---------------------------------------------------------------- réouverture, clôture, persistance

    @Test
    void uneNouvelleAlerteRouvreUnIncidentResoluAvantSaCloture() {
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));
        Long id = publicateur.dernier().id();
        transaction.executeWithoutResult(s -> {
            Incident i = charger(id);
            i.acquitter("operateur", horloge.instant());
            i.resoudre("operateur", "Batterie remplacée sur site", horloge.instant().plusSeconds(60));
            incidents.save(i);
        });
        horloge.avancer(Duration.ofHours(2));
        assertThat(service.cloturerEchus()).isZero(); // pas encore 24 h

        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));
        assertThat(incidents.count()).isEqualTo(1);
        IncidentDto dto = publicateur.dernier();
        assertThat(dto.id()).isEqualTo(id);
        assertThat(dto.statut()).isEqualTo(StatutIncident.OUVERT);
        assertThat(dto.reouvertures()).isEqualTo(1);
        assertThat(dto.debutSla()).isEqualTo(horloge.instant());
    }

    @Test
    void laClotureAutomatiqueSeFaitApres24HeuresEtEstIdempotente() {
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));
        Long id = publicateur.dernier().id();
        Instant resoluLe = horloge.instant().plusSeconds(120);
        transaction.executeWithoutResult(s -> {
            Incident i = charger(id);
            i.acquitter("operateur", horloge.instant());
            i.resoudre("operateur", "Batterie remplacée sur site", resoluLe);
            incidents.save(i);
        });
        horloge.regler(resoluLe.plus(Duration.ofHours(23)));
        assertThat(service.cloturerEchus()).isZero();
        horloge.regler(resoluLe.plus(Duration.ofHours(24)));
        assertThat(service.cloturerEchus()).isEqualTo(1);
        assertThat(service.cloturerEchus()).isZero();
        assertThat(publicateur.dernier().statut()).isEqualTo(StatutIncident.CLOTURE);
        assertThat(publicateur.dernier().clotureLe()).isEqualTo(horloge.instant());
    }

    @Test
    void lAggregatEstRelisibleAvecSaChronologieEtSesEscalades() {
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));
        Long id = publicateur.dernier().id();
        transaction.executeWithoutResult(s -> {
            Incident i = charger(id);
            i.enregistrerEscalade(NiveauEscalade.RAPPEL, horloge.instant().plusSeconds(600));
            i.enregistrerEscalade(NiveauEscalade.ESCALADE_1, horloge.instant().plusSeconds(960));
            incidents.save(i);
        });
        transaction.executeWithoutResult(s -> {
            Incident i = charger(id);
            assertThat(i.paliersEmis()).containsExactlyInAnyOrder(NiveauEscalade.RAPPEL, NiveauEscalade.ESCALADE_1);
            assertThat(i.escaladeMax()).isEqualTo(NiveauEscalade.ESCALADE_1);
            assertThat(i.getEvenements()).hasSize(3); // ouverture + 2 escalades
            assertThat(i.getAlertes()).hasSize(1);
        });
    }

    @Test
    void lesNumerosSontDerivesDeLIdentifiantEtCroissants() {
        service.traiterAlerte(ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE));
        service.traiterAlerte(ouverte("TN-SFX-001", "BATTERIE_PCT", Severite.CRITIQUE));
        List<IncidentDto> publies = publicateur.publies;
        assertThat(publies.get(1).id()).isGreaterThan(publies.get(0).id());
        assertThat(publies.get(0).numero()).isEqualTo(String.format("INC-%04d", publies.get(0).id()));
    }

    @Test
    void laResolutionGroupeeResoutLesIncidentsProposesEtLaisseLesAutres() {
        AlerteRecue a1 = ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE);
        AlerteRecue a2 = ouverte("TN-SOU-002", "ECRAN_ACTIF", Severite.MAJEURE);
        AlerteRecue a3 = ouverte("TN-SOU-003", "DEBIT_MBPS", Severite.MINEURE);
        service.traiterAlerte(a1);
        service.traiterAlerte(a2);
        service.traiterAlerte(a3);
        service.traiterAlerte(resolue(a1, horloge.instant()));
        service.traiterAlerte(resolue(a2, horloge.instant()));

        assertThat(service.resolvables()).hasSize(2);
        assertThat(service.resoudreResolvables("operateur", "recette : données de test")).isEqualTo(2);

        assertThat(incidents.findAll()).extracting(Incident::getPorteurCode, Incident::getStatut)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("TN-SOU-001", StatutIncident.RESOLU),
                        org.assertj.core.groups.Tuple.tuple("TN-SOU-002", StatutIncident.RESOLU),
                        org.assertj.core.groups.Tuple.tuple("TN-SOU-003", StatutIncident.OUVERT));
        assertThat(service.resolvables()).isEmpty();
        assertThat(service.resoudreResolvables("operateur", "recette : données de test")).isZero();
    }

    @Test
    void laReevaluationRepareUnIncidentDontLaPropositionNAvaitPasEteCalculee() {
        AlerteRecue a = ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE);
        service.traiterAlerte(a);
        service.traiterAlerte(resolue(a, horloge.instant()));
        Long id = incidents.findAll().get(0).getId();
        // état hérité d'avant la règle : alertes résolues mais proposition jamais enregistrée
        transaction.executeWithoutResult(s -> {
            Incident i = incidents.findById(id).orElseThrow();
            org.springframework.test.util.ReflectionTestUtils.setField(i, "resolutionProposee", false);
            incidents.save(i);
        });

        assertThat(service.reevaluerPropositions()).isEqualTo(1);
        assertThat(service.resolvables()).containsExactly(id);
        assertThat(service.reevaluerPropositions()).isZero();
    }

    @Test
    void lesEvenementsRejouesApresUnRedemarrageNeRouvrentNiNeDupliquentRien() {
        AlerteRecue a1 = ouverte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE);
        AlerteRecue a2 = ouverte("TN-SOU-001", "ECRAN_ACTIF", Severite.MAJEURE);
        service.traiterAlerte(a1);
        service.traiterAlerte(a2);
        horloge.avancer(Duration.ofMinutes(1));
        service.traiterAlerte(resolue(a1, horloge.instant()));
        service.traiterAlerte(resolue(a2, horloge.instant()));
        Long id = incidents.findAll().get(0).getId();
        service.resoudre(id, "operateur", "Constat sur site, panne terminée");
        int publiesAvant = publicateur.publies.size();

        // « redémarrage » : tout l'historique du topic est rejoué, dans l'ordre et à l'envers
        horloge.avancer(Duration.ofMinutes(5));
        for (AlerteRecue e : List.of(a1, a2, resolue(a1, ConfigTestIncidents.DEPART.plusSeconds(60)),
                resolue(a2, ConfigTestIncidents.DEPART.plusSeconds(60)), a2, a1)) {
            service.traiterAlerte(e);
        }
        // une alerte ancienne jamais vue (ouverte avant la résolution) ne rouvre pas non plus
        service.traiterAlerte(new AlerteRecue(SEQUENCE.incrementAndGet(), "TN-SOU-001", "Règle DEBIT_MBPS", "DEBIT_MBPS",
                Severite.MINEURE, StatutAlerte.OUVERTE, "Débit ancien", ConfigTestIncidents.DEPART.plusSeconds(30), null,
                TypeAlerte.REGLE));

        assertThat(incidents.count()).isEqualTo(1);
        Incident i = charger(id);
        assertThat(i.getStatut()).isEqualTo(StatutIncident.RESOLU);
        assertThat(i.getReouvertures()).isZero();

        // après clôture, un ancien événement ne crée pas de nouvel incident ; une vraie nouvelle alerte, si
        horloge.avancer(Duration.ofHours(25));
        assertThat(service.cloturerEchus()).isEqualTo(1);
        service.traiterAlerte(new AlerteRecue(SEQUENCE.incrementAndGet(), "TN-SOU-001", "Règle DEBIT_MBPS", "DEBIT_MBPS",
                Severite.MINEURE, StatutAlerte.OUVERTE, "Débit ancien 2", ConfigTestIncidents.DEPART.plusSeconds(20), null,
                TypeAlerte.REGLE));
        assertThat(incidents.count()).isEqualTo(1);
        service.traiterAlerte(ouverte("TN-SOU-001", "DEBIT_MBPS", Severite.MINEURE));
        assertThat(incidents.count()).isEqualTo(2);
    }
}
