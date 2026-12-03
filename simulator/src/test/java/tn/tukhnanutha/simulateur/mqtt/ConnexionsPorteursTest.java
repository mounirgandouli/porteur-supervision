package tn.tukhnanutha.simulateur.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tn.tukhnanutha.simulateur.config.MqttProperties;
import tn.tukhnanutha.simulateur.modele.*;
import tn.tukhnanutha.simulateur.parc.ClientParc;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConnexionsPorteursTest {
    @Test void chaquePorteurPossedeSaConnexionEtLeRetraitLaFerme() throws Exception {
        var builder = org.springframework.web.client.RestClient.builder();
        var serveur = org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        ClientParc parc = new ClientParc(builder,
            new tn.tukhnanutha.simulateur.config.ParcProperties("http://parc", 30000),
            new tn.tukhnanutha.simulateur.parc.FournisseurJeton() {
                public String jeton() { return "jeton-test"; }
                public void invalider() {}
            });
        var proprietes = new MqttProperties("tcp://broker:1883","simulateur","porteurs/{code}/telemetry",
            "simulateur/pannes","porteurs/+/commandes","porteurs/{code}/commandes/ack",1);
        Map<String, IMqttClient> clients = Map.of("TN-SOU-001", mock(IMqttClient.class, withSettings().mockMaker(org.mockito.MockMakers.PROXY)), "TN-SFX-002", mock(IMqttClient.class, withSettings().mockMaker(org.mockito.MockMakers.PROXY)));
        for (String code : clients.keySet()) {
            serveur.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                "http://parc/interne/mqtt/porteurs/" + code)).andRespond(
                org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                    "{\"utilisateur\":\"" + code + "\",\"motDePasse\":\"secret-test-" + code + "\"}",
                    org.springframework.http.MediaType.APPLICATION_JSON));
            when(clients.get(code).isConnected()).thenReturn(true);
        }
        // Exécuteur direct : la connexion se fait dans l'appel, ce qui rend le test déterministe.
        PublicateurMqtt mqtt = new PublicateurMqtt(proprietes, new ObjectMapper().findAndRegisterModules(), parc,
                Runnable::run, System::currentTimeMillis) {
            @Override IMqttClient creerClient(String code) { return clients.get(code); }
        };
        var sou = new FichePorteur("TN-SOU-001", TypePorteur.C, "Sousse",35.8,10.6,"EN_SERVICE");
        var sfx = new FichePorteur("TN-SFX-002", TypePorteur.C, "Sfax",34.7,10.7,"EN_SERVICE");
        mqtt.synchroniser(List.of(sou, sfx));
        for (String code : clients.keySet()) {
            mqtt.publier(new Telemetrie(code,"C","Ville",35,10,Instant.EPOCH,"12:00",80,100,0,50,3,10,
                true,25,40,10,false,"test"));
            var options = ArgumentCaptor.forClass(MqttConnectOptions.class);
            verify(clients.get(code)).connect(options.capture());
            assertEquals(code, options.getValue().getUserName());
            assertTrue(Arrays.equals(("secret-test-" + code).toCharArray(), options.getValue().getPassword()));
            verify(clients.get(code)).subscribe("porteurs/" + code + "/commandes", 1);
            verify(clients.get(code)).publish(eq("porteurs/" + code + "/telemetry"), any(byte[].class), eq(1), eq(false));
        }
        mqtt.synchroniser(List.of(sfx));
        verify(clients.get(sou.code())).close();
        verify(clients.get(sfx.code()), never()).close();
        mqtt.accuser(sou.code(), new AccuseCommande(1L,"EXECUTEE","Terminée", Instant.EPOCH));
        verify(clients.get(sou.code()), never()).publish(eq("porteurs/" + sou.code() + "/commandes/ack"),
            any(byte[].class), anyInt(), anyBoolean());
        mqtt.fermer();
        serveur.verify();
    }
}
