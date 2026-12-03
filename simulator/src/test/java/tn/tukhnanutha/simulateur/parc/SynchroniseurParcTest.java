package tn.tukhnanutha.simulateur.parc;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.simulateur.MoteurSimulation;
import tn.tukhnanutha.simulateur.config.MqttProperties;
import tn.tukhnanutha.simulateur.config.ParcProperties;
import tn.tukhnanutha.simulateur.config.SimulateurProperties;
import tn.tukhnanutha.simulateur.mqtt.PublicateurMqtt;

import java.net.SocketTimeoutException;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SynchroniseurParcTest {

    @Test
    void unJetonRefuseEstExpliqueEtPasPresenteCommeUnePanneReseau() {
        var refus = org.springframework.web.client.HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden",
                org.springframework.http.HttpHeaders.EMPTY, new byte[0], null);
        var indisponible = org.springframework.web.client.HttpServerErrorException.create(HttpStatus.BAD_GATEWAY, "KO",
                org.springframework.http.HttpHeaders.EMPTY, new byte[0], null);
        org.junit.jupiter.api.Assertions.assertTrue(SynchroniseurParc.indice(refus).contains("SIMULATEUR"));
        assertEquals("", SynchroniseurParc.indice(indisponible));
        assertEquals("", SynchroniseurParc.indice(new org.springframework.web.client.ResourceAccessException("délai")));
    }

    private static final String LISTE = "http://parc/api/parc/porteurs?inclureRetires=true";
    private static final String CREATION = "http://parc/api/parc/porteurs";

    private MockRestServiceServer serveur;
    private MoteurSimulation moteur;
    private SynchroniseurParc synchroniseur;

    @BeforeEach
    void preparer() {
        RestClient.Builder builder = RestClient.builder();
        serveur = MockRestServiceServer.bindTo(builder).build();
        var proprietes = new SimulateurProperties(24, 5000, 288, 8, 0.004, true, 2026, 0, 0);
        // Publicateur jamais connecté : seul le registre est testé ici.
        var publicateur = new PublicateurMqtt(new MqttProperties("tcp://nulle-part:1883", "test", "t/{code}", "simulateur/pannes", "porteurs/+/commandes", "porteurs/{code}/commandes/ack", 1),
                new ObjectMapper());
        moteur = new MoteurSimulation(proprietes, publicateur);
        FournisseurJeton jetons = new FournisseurJeton() {
            @Override
            public String jeton() {
                return "jeton-de-test";
            }

            @Override
            public void invalider() {
            }
        };
        synchroniseur = new SynchroniseurParc(new ClientParc(builder, new ParcProperties("http://parc", 30000), jetons),
                moteur, proprietes);
    }

    @Test
    void unParcVideRecoitLeJeuDeDonneesInitialPuisEstSimule() {
        serveur.expect(once(), requestTo(LISTE))
                .andExpect(header("Authorization", "Bearer jeton-de-test"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        serveur.expect(once(), requestTo(CREATION))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer jeton-de-test"))
                .andExpect(content().string(containsString("\"code\":\"TN-TUN-001\"")))
                .andExpect(content().string(containsString("\"ville\":\"Tunis\"")))
                .andRespond(withStatus(HttpStatus.CREATED));
        serveur.expect(times(23), requestTo(CREATION)).andRespond(withStatus(HttpStatus.CREATED));
        serveur.expect(once(), requestTo(LISTE)).andRespond(withSuccess("""
                [{"code": "TN-TUN-001", "type": "C", "ville": "Tunis", "latitude": 36.8, "longitude": 10.18,
                  "statut": "PLANIFIE", "supprimable": true},
                 {"code": "TN-SOU-001", "type": "A", "ville": "Sousse", "latitude": 35.8, "longitude": 10.6,
                  "statut": "PLANIFIE", "supprimable": true}]""", MediaType.APPLICATION_JSON));

        synchroniseur.synchroniser();

        serveur.verify();
        assertEquals(2, moteur.nombrePorteurs());
    }

    @Test
    void unPorteurAjouteDansLInterfaceEstSimuleALaSynchronisationSuivante() {
        serveur.expect(once(), requestTo(LISTE)).andRespond(withSuccess("""
                [{"code": "TN-TUN-001", "type": "C", "ville": "Tunis", "latitude": 36.8, "longitude": 10.18,
                  "statut": "EN_SERVICE"}]""", MediaType.APPLICATION_JSON));
        serveur.expect(once(), requestTo(LISTE)).andRespond(withSuccess("""
                [{"code": "TN-TUN-001", "type": "C", "ville": "Tunis", "latitude": 36.8, "longitude": 10.18,
                  "statut": "EN_SERVICE"},
                 {"code": "TN-SFX-009", "type": "B", "ville": "Sfax", "latitude": 34.74, "longitude": 10.76,
                  "statut": "PLANIFIE"}]""", MediaType.APPLICATION_JSON));

        synchroniseur.synchroniser();
        assertEquals(1, moteur.nombrePorteurs());
        synchroniseur.synchroniser();
        assertEquals(2, moteur.nombrePorteurs());
        serveur.verify();
    }

    @Test
    void unServiceParcInjoignableNArretePasLaSimulation() {
        serveur.expect(once(), requestTo(LISTE)).andRespond(withSuccess("""
                [{"code": "TN-TUN-001", "type": "C", "ville": "Tunis", "latitude": 36.8, "longitude": 10.18,
                  "statut": "EN_SERVICE"}]""", MediaType.APPLICATION_JSON));
        serveur.expect(once(), requestTo(LISTE)).andRespond(withException(new SocketTimeoutException("délai dépassé")));

        synchroniseur.synchroniser();
        synchroniseur.synchroniser();

        assertEquals(1, moteur.nombrePorteurs(), "on garde les Porteurs connus");
        serveur.verify();
    }
}
