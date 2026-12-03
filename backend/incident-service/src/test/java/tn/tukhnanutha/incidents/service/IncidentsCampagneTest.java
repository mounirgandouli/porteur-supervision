package tn.tukhnanutha.incidents.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.domaine.Priorite;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.domaine.TypeEvenement;
import tn.tukhnanutha.incidents.kafka.AlerteRecue;
import tn.tukhnanutha.incidents.kafka.CampagneRecue;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** BF12 : un écran éteint pendant une campagne en cours relève l'incident du Porteur à Haute au moins, avec la mention. */
@SpringBootTest
@Import(ConfigTestIncidents.class)
class IncidentsCampagneTest {

    private static final AtomicLong SEQUENCE = new AtomicLong(9000);
    private static final String MENTION = "Écran éteint pendant la campagne « Soldes d'hiver » (annonceur Délice SA)";

    @Autowired IncidentService service;
    @Autowired IncidentRepository incidents;
    @Autowired HorlogeReglable horloge;
    @Autowired ConfigTestIncidents.PublicateurMemoire publicateur;

    @BeforeEach
    void remettreAZero() {
        incidents.deleteAll();
        publicateur.publies.clear();
        horloge.regler(ConfigTestIncidents.DEPART);
    }

    private AlerteRecue alerte(String porteur, String metrique, Severite severite) {
        return new AlerteRecue(SEQUENCE.incrementAndGet(), porteur, "Règle " + metrique, metrique, severite,
                StatutAlerte.OUVERTE, "Alerte " + metrique, horloge.instant(), null, TypeAlerte.REGLE);
    }

    private CampagneRecue evenement(String type, long interruption, String porteur, String cause) {
        Instant debut = horloge.instant().minusSeconds(40);
        return new CampagneRecue(type, interruption, porteur, 5L, "Soldes d'hiver", "Délice SA", cause, debut,
                CampagneRecue.FIN.equals(type) ? horloge.instant() : null);
    }

    @Test
    void unIncidentMineurExistantMonteAHauteAvecLaMentionEtDeNouvellesEcheances() {
        service.traiterAlerte(alerte("TN-TUN-001", "DEBIT_MBPS", Severite.MINEURE));
        var avant = publicateur.dernier();
        assertThat(avant.priorite()).isEqualTo(Priorite.MOYENNE);

        service.traiterCampagne(evenement(CampagneRecue.DEBUT, 41, "TN-TUN-001", "ECRAN_ETEINT"));

        var apres = publicateur.dernier();
        assertThat(apres.id()).as("même incident").isEqualTo(avant.id());
        assertThat(apres.priorite()).isEqualTo(Priorite.HAUTE);
        assertThat(apres.alertes()).hasSize(2);
        assertThat(apres.alertes()).anySatisfy(a -> {
            assertThat(a.message()).isEqualTo(MENTION);
            assertThat(a.metrique()).isEqualTo("ECRAN_ACTIF");
        });
        assertThat(apres.evenements()).extracting(e -> e.type())
                .contains(TypeEvenement.PRIORITE_RELEVEE, TypeEvenement.ALERTE_RATTACHEE);
        assertThat(apres.evenements()).anyMatch(e -> e.detail().contains(MENTION));
        // SLA Haute : acquittement en 30 min à partir du début de l'incident
        assertThat(Duration.between(apres.debutSla(), apres.echeanceAcquittement())).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void unIncidentCritiqueResteCritique() {
        service.traiterAlerte(alerte("TN-TUN-001", "BATTERIE_PCT", Severite.CRITIQUE));
        service.traiterCampagne(evenement(CampagneRecue.DEBUT, 42, "TN-TUN-001", "PANNE"));
        assertThat(publicateur.dernier().priorite()).isEqualTo(Priorite.CRITIQUE);
        assertThat(publicateur.dernier().alertes()).hasSize(2);
    }

    @Test
    void sansIncidentActifUnIncidentHauteEstOuvertAvecLaMention() {
        service.traiterCampagne(evenement(CampagneRecue.DEBUT, 43, "TN-SFX-002", "ECRAN_ETEINT"));
        assertThat(incidents.count()).isEqualTo(1);
        var dto = publicateur.dernier();
        assertThat(dto.porteurCode()).isEqualTo("TN-SFX-002");
        assertThat(dto.priorite()).isEqualTo(Priorite.HAUTE);
        assertThat(dto.statut().name()).isEqualTo("OUVERT");
        assertThat(dto.evenements().get(0).detail()).contains(MENTION);
    }

    @Test
    void lEvenementRejoueNeCreeNiDoublonNiNouvelIncident() {
        var e = evenement(CampagneRecue.DEBUT, 44, "TN-TUN-001", "ECRAN_ETEINT");
        service.traiterCampagne(e);
        service.traiterCampagne(e);
        assertThat(incidents.count()).isEqualTo(1);
        assertThat(publicateur.dernier().alertes()).hasSize(1);
    }

    @Test
    void laFinDeLInterruptionRésoutLAlerteEtIgnoreLesCausesSansRapport() {
        service.traiterCampagne(evenement(CampagneRecue.DEBUT, 45, "TN-TUN-001", "ECRAN_ETEINT"));
        assertThat(publicateur.dernier().alertes().get(0).statut()).isEqualTo(StatutAlerte.OUVERTE);
        horloge.avancer(Duration.ofMinutes(3));
        service.traiterCampagne(evenement(CampagneRecue.FIN, 45, "TN-TUN-001", "ECRAN_ETEINT"));
        assertThat(publicateur.dernier().alertes().get(0).statut()).isEqualTo(StatutAlerte.RESOLUE);

        long avant = incidents.count();
        service.traiterCampagne(evenement(CampagneRecue.DEBUT, 46, "TN-AUTRE", "HORS_LIGNE"));
        service.traiterCampagne(evenement(CampagneRecue.DEBUT, 47, "TN-AUTRE", "MAINTENANCE"));
        service.traiterCampagne(evenement("AUTRE", 48, "TN-AUTRE", "ECRAN_ETEINT"));
        service.traiterCampagne(evenement(CampagneRecue.FIN, 49, "TN-INCONNU", "ECRAN_ETEINT"));
        service.traiterCampagne(null);
        assertThat(incidents.count()).isEqualTo(avant);
    }

    @Test
    void lePremierMessageKafkaReelEstLu() throws Exception {
        ObjectMapper om = new ObjectMapper().registerModule(new JavaTimeModule());
        String json = "{\"type\":\"INTERRUPTION_DEBUT\",\"interruptionId\":12,\"porteurCode\":\"TN-TUN-001\","
                + "\"campagneId\":5,\"campagneTitre\":\"Soldes d'hiver\",\"annonceur\":\"Délice SA\","
                + "\"cause\":\"ECRAN_ETEINT\",\"debut\":\"2026-11-04T09:59:20Z\",\"fin\":null,\"champInconnu\":1}";
        CampagneRecue e = om.readValue(json, CampagneRecue.class);
        AlerteRecue a = e.versAlerteRecue();
        assertThat(a.id()).isEqualTo(-12L);
        assertThat(a.metrique()).isEqualTo("ECRAN_ACTIF");
        assertThat(a.severite()).isEqualTo(Severite.MAJEURE);
        assertThat(a.message()).isEqualTo(MENTION);
    }
}
