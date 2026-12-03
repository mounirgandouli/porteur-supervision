package tn.tukhnanutha.simulateur.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import tn.tukhnanutha.simulateur.config.MqttProperties;
import tn.tukhnanutha.simulateur.config.ParcProperties;
import tn.tukhnanutha.simulateur.modele.FichePorteur;
import tn.tukhnanutha.simulateur.modele.Telemetrie;
import tn.tukhnanutha.simulateur.modele.TypePorteur;
import tn.tukhnanutha.simulateur.parc.ClientParc;
import tn.tukhnanutha.simulateur.parc.FournisseurJeton;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Reconnexion hors verrou : un broker coupé ne bloque aucun autre Porteur, attente progressive par Porteur. */
class ReconnexionPorteursTest {
    private final MqttProperties proprietes = new MqttProperties("tcp://broker:1883", "simulateur",
        "porteurs/{code}/telemetry", "simulateur/pannes", "porteurs/+/commandes", "porteurs/{code}/commandes/ack", 1);

    private ClientParc parcAvecIdentifiants(String... codes) {
        var builder = org.springframework.web.client.RestClient.builder();
        var serveur = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        for (String code : codes) {
            for (int i = 0; i < 20; i++) {
                serveur.expect(MockRestRequestMatchers.requestTo("http://parc/interne/mqtt/porteurs/" + code))
                    .andRespond(MockRestResponseCreators.withSuccess(
                        "{\"utilisateur\":\"" + code + "\",\"motDePasse\":\"secret-test-" + code + "\"}",
                        MediaType.APPLICATION_JSON));
            }
        }
        return new ClientParc(builder, new ParcProperties("http://parc", 30000), new FournisseurJeton() {
            public String jeton() { return "jeton-test"; }
            public void invalider() {}
        });
    }

    private static IMqttClient faux(boolean connecte) {
        IMqttClient c = mock(IMqttClient.class, withSettings().mockMaker(org.mockito.MockMakers.PROXY));
        when(c.isConnected()).thenReturn(connecte);
        return c;
    }

    private static Telemetrie mesure(String code) {
        return new Telemetrie(code, "C", "Ville", 35, 10, Instant.EPOCH, "12:00", 80, 100, 0, 50, 3, 10,
            true, 25, 40, 10, false, "test");
    }

    private static FichePorteur fiche(String code) {
        return new FichePorteur(code, TypePorteur.C, "Sousse", 35.8, 10.6, "EN_SERVICE");
    }

    @Test
    void unBrokerCoupePourUnPorteurNeBloquePasLesAutres() throws Exception {
        CountDownLatch bloque = new CountDownLatch(1), entre = new CountDownLatch(1);
        IMqttClient lent = faux(false), sain = faux(true);
        doAnswer(a -> { entre.countDown(); bloque.await(10, TimeUnit.SECONDS); throw new MqttException(32103); })
            .when(lent).connect(any(MqttConnectOptions.class));
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            PublicateurMqtt mqtt = new PublicateurMqtt(proprietes, new ObjectMapper().findAndRegisterModules(),
                parcAvecIdentifiants("TN-LENT-001", "TN-SAIN-002"), pool, System::currentTimeMillis) {
                @Override IMqttClient creerClient(String code) { return "TN-LENT-001".equals(code) ? lent : sain; }
            };
            mqtt.synchroniser(List.of(fiche("TN-LENT-001"), fiche("TN-SAIN-002")));

            long debut = System.nanoTime();
            mqtt.publier(mesure("TN-LENT-001")); // lance la connexion en arrière-plan et rend la main
            assertTrue(entre.await(2, TimeUnit.SECONDS), "la connexion du Porteur lent est en cours");
            mqtt.publier(mesure("TN-SAIN-002")); // 1re passe : connexion du Porteur sain en arrière-plan
            verify(sain, timeout(2000)).connect(any(MqttConnectOptions.class));
            mqtt.publier(mesure("TN-SAIN-002")); // 2e passe : publié, alors que le lent est toujours bloqué
            verify(sain, timeout(2000)).publish(eq("porteurs/TN-SAIN-002/telemetry"), any(byte[].class), eq(1), eq(false));
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - debut) < 2000,
                "Aucun appel de publication n'a attendu la connexion bloquée");
            verify(lent, never()).publish(anyString(), any(byte[].class), anyInt(), anyBoolean());
        } finally {
            bloque.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void lAttenteEstProgressiveParPorteurPuisLaConnexionReprend() throws Exception {
        AtomicLong horloge = new AtomicLong(1_000_000);
        IMqttClient client = faux(false);
        Map<String, Integer> tentatives = new ConcurrentHashMap<>();
        doAnswer(a -> { tentatives.merge("A", 1, Integer::sum); throw new MqttException(32103); })
            .when(client).connect(any(MqttConnectOptions.class));
        PublicateurMqtt mqtt = new PublicateurMqtt(proprietes, new ObjectMapper().findAndRegisterModules(),
            parcAvecIdentifiants("TN-SOU-001"), Runnable::run, horloge::get) {
            @Override IMqttClient creerClient(String code) { return client; }
        };
        mqtt.synchroniser(List.of(fiche("TN-SOU-001")));

        mqtt.publier(mesure("TN-SOU-001"));
        assertEquals(1, tentatives.get("A"), "première tentative immédiate");
        mqtt.publier(mesure("TN-SOU-001"));
        mqtt.publier(mesure("TN-SOU-001"));
        assertEquals(1, tentatives.get("A"), "pas de nouvelle tentative pendant l'attente (1 s + aléa)");

        horloge.addAndGet(1_300);
        mqtt.publier(mesure("TN-SOU-001"));
        assertEquals(2, tentatives.get("A"), "deuxième tentative une fois l'attente écoulée");
        horloge.addAndGet(1_300);
        mqtt.publier(mesure("TN-SOU-001"));
        assertEquals(2, tentatives.get("A"), "l'attente a doublé (2 s) : 1,3 s ne suffit plus");
        horloge.addAndGet(1_500);
        mqtt.publier(mesure("TN-SOU-001"));
        assertEquals(3, tentatives.get("A"));

        // Le broker revient : la connexion aboutit, puis les mesures partent.
        doNothing().when(client).connect(any(MqttConnectOptions.class));
        when(client.isConnected()).thenReturn(true);
        horloge.addAndGet(60_000 * 2);
        mqtt.publier(mesure("TN-SOU-001"));
        verify(client).publish(eq("porteurs/TN-SOU-001/telemetry"), any(byte[].class), eq(1), eq(false));
    }

    @Test
    void lAttenteEstPlafonneeEtLAleatoireBorne() {
        assertTrue(PublicateurMqtt.attenteMs(1) >= 1_000 && PublicateurMqtt.attenteMs(1) <= 1_200);
        assertTrue(PublicateurMqtt.attenteMs(3) >= 4_000 && PublicateurMqtt.attenteMs(3) <= 4_800);
        for (int echecs : new int[]{7, 15, 100}) {
            long attente = PublicateurMqtt.attenteMs(echecs);
            assertTrue(attente >= 60_000 && attente <= 72_000, "plafond 60 s (+20 % d'aléa) : " + attente);
        }
    }

    @Test
    void unPorteurRetireNeSeReconnectePas() throws Exception {
        IMqttClient client = faux(false);
        PublicateurMqtt mqtt = new PublicateurMqtt(proprietes, new ObjectMapper().findAndRegisterModules(),
            parcAvecIdentifiants("TN-SOU-001"), Runnable::run, System::currentTimeMillis) {
            @Override IMqttClient creerClient(String code) { return client; }
        };
        mqtt.synchroniser(List.of(new FichePorteur("TN-SOU-001", TypePorteur.C, "Sousse", 35.8, 10.6, "RETIRE")));
        mqtt.publier(mesure("TN-SOU-001"));
        verify(client, never()).connect(any(MqttConnectOptions.class));
    }
}
