package tn.tukhnanutha.incidents.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import tn.tukhnanutha.incidents.domaine.AlerteIncident;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.StatutIntervention;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Lecture des deux formes de messages du topic « alertes » et du message d'intervention. */
class AbonnesIncidentsTest {

    private final ObjectMapper om = new ObjectMapper().registerModule(new JavaTimeModule());

    private static final String ALERTE = """
            {"id": 12, "porteurCode": "TN-SOU-001", "regleId": 3, "regleNom": "Batterie < 10 %", "metrique": "BATTERIE_PCT",
             "severite": "CRITIQUE", "statut": "OUVERTE", "message": "Batterie à 8 %", "valeurDeclenchement": 8.0,
             "derniereValeur": 8.0, "ouverteAt": "2026-11-04T10:00:00Z", "acquitteeAt": null, "resolueAt": null,
             "clotureeAt": null, "resolutionAutomatique": false, "commentaireResolution": null, "interventionId": null,
             "type": "REGLE", "champInconnu": 1}""";
    // l'ancien format n'avait pas de champ « type » : on le retire en gardant un JSON valide

    @Test
    void lenveloppeDuServiceAlertesEstLue() throws Exception {
        AlerteRecue a = AbonnesIncidents.lireAlerte("{\"type\":\"NOUVELLE\",\"alerte\":" + ALERTE + "}", om);
        assertThat(a.id()).isEqualTo(12);
        assertThat(a.porteurCode()).isEqualTo("TN-SOU-001");
        assertThat(a.severite()).isEqualTo(Severite.CRITIQUE);
        assertThat(a.type()).isEqualTo(TypeAlerte.REGLE);
        assertThat(a.ouverteAt()).isEqualTo(Instant.parse("2026-11-04T10:00:00Z"));
    }

    @Test
    void uneAncienneAlerteBruteSansTypeEstLueCommeUneAlerteDeRegle() throws Exception {
        String ancienne = ALERTE.replace("\"type\": \"REGLE\",", "");
        AlerteRecue a = AbonnesIncidents.lireAlerte(ancienne, om);
        assertThat(a.type()).isNull();
        AlerteIncident converti = a.versAlerteIncident();
        assertThat(converti.getType()).isEqualTo(TypeAlerte.REGLE);
        assertThat(converti.getStatut()).isEqualTo(StatutAlerte.OUVERTE);
    }

    @Test
    void lesChampsTropLongsSontTronques() throws Exception {
        AlerteRecue a = AbonnesIncidents.lireAlerte(ALERTE.replace("Batterie à 8 %", "x".repeat(900)), om);
        assertThat(a.versAlerteIncident().getMessage()).hasSize(500);
    }

    @Test
    void lInterventionEstLueAvecSonIncident() throws Exception {
        String json = "{\"id\": 7, \"porteurCode\": \"TN-SOU-001\", \"incidentId\": 42, \"alerteId\": 3, "
                + "\"technicien\": \"technicien\", \"statut\": \"EN_COURS\", \"createur\": \"operateur\", \"titre\": \"t\"}";
        InterventionRecue r = om.readValue(json, InterventionRecue.class);
        assertThat(r.incidentId()).isEqualTo(42);
        assertThat(r.statut()).isEqualTo(StatutIntervention.EN_COURS);
        assertThat(r.createur()).isEqualTo("operateur");
    }
}
