package tn.tukhnanutha.parc.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** Broker réel isolé : activer explicitement MQTT_TEST_BROKER, sans journaliser les secrets. */
@EnabledIfEnvironmentVariable(named = "MQTT_TEST_BROKER", matches = ".+")
class SecuriteBrokerMqttTest {
    private final String serveur = System.getenv("MQTT_TEST_BROKER");
    private final AdministrationDynamique administration = new AdministrationDynamique(
        serveur, "parc-service", System.getenv("MQTT_PARC_MOT_DE_PASSE"), new ObjectMapper());

    private MqttClient connecter(String utilisateur, String secret) throws Exception {
        MqttClient client = new MqttClient(serveur, "verification-" + UUID.randomUUID(), new MemoryPersistence());
        try {
            MqttConnectOptions options = new MqttConnectOptions();
            options.setCleanSession(true);
            options.setConnectionTimeout(3);
            if (utilisateur != null) options.setUserName(utilisateur);
            if (secret != null) options.setPassword(secret.toCharArray());
            client.setTimeToWait(3000);
            client.connect(options);
            return client;
        } catch (Exception e) { client.close(); throw e; }
    }
    private void fermer(MqttClient client) throws Exception {
        if (client != null) { if (client.isConnected()) client.disconnect(); client.close(); }
    }
    @Test void anonymeEtMotDePasseAbsentRefuses() {
        assertThrows(MqttException.class, () -> connecter(null, null));
        assertThrows(MqttException.class, () -> connecter("telemetry-service", null));
        assertThrows(MqttException.class, () -> connecter("telemetry-service", "incorrect"));
    }
    @Test void motDePasseRealigneListeEtResynchronisationDesRolesSurLeBrokerReel() throws Exception {
        String code = "TN-SYN-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String ancien = UUID.randomUUID().toString(), nouveau = UUID.randomUUID().toString();
        MqttClient client = null;
        try {
            administration.assurer(code, ancien);          // création
            administration.assurer(code, nouveau);         // compte existant : mot de passe réaligné, pas d'échec
            assertTrue(administration.lister().contains(code), "listClients voit le compte");
            assertThrows(MqttException.class, () -> connecter(code, ancien));
            client = connecter(code, nouveau);
            // Resynchronisation des rôles et ACL : idempotente, et le compte garde exactement ses droits.
            administration.resynchroniserRoles();
            administration.resynchroniserRoles();
            BlockingQueue<String> mesures = new LinkedBlockingQueue<>();
            MqttClient telemetrie = connecter("telemetry-service", System.getenv("MQTT_TELEMETRIE_MOT_DE_PASSE"));
            try {
                telemetrie.subscribe("porteurs/+/telemetry", 1, (t, m) -> mesures.add(t));
                client.publish("porteurs/" + code + "/telemetry", "{}".getBytes(), 1, false);
                assertEquals("porteurs/" + code + "/telemetry", mesures.poll(3, TimeUnit.SECONDS));
                client.publish("porteurs/AUTRE/telemetry", "{}".getBytes(), 1, false);
                assertNull(mesures.poll(600, TimeUnit.MILLISECONDS), "l'ACL %u survit à la resynchronisation");
            } finally { fermer(telemetrie); }
            administration.supprimer(code);
            assertFalse(administration.lister().contains(code));
        } finally {
            fermer(client);
            administration.supprimer(code);
        }
    }
    @Test void uneSeuleConnexionAdministrationSertPlusieursCommandes() throws Exception {
        String code = "TN-UNE-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        try {
            for (int i = 0; i < 20; i++) administration.assurer(code, UUID.randomUUID().toString());
            assertTrue(administration.lister().contains(code));
        } finally { administration.supprimer(code); }
    }
    @Test void isolementParPorteurCommandesAccusesEtRevocation() throws Exception {
        String premier = UUID.randomUUID().toString(), second = UUID.randomUUID().toString();
        administration.supprimer("TN-SOU-001"); administration.supprimer("TN-SFX-002");
        administration.assurer("TN-SOU-001", premier); administration.assurer("TN-SFX-002", second);
        MqttClient sou = null, sfx = null, telemetrie = null, commandes = null, simulateur = null;
        try {
            sou = connecter("TN-SOU-001", premier); sfx = connecter("TN-SFX-002", second);
            telemetrie = connecter("telemetry-service", System.getenv("MQTT_TELEMETRIE_MOT_DE_PASSE"));
            commandes = connecter("commande-service", System.getenv("MQTT_COMMANDES_MOT_DE_PASSE"));
            simulateur = connecter("simulateur", System.getenv("MQTT_SIMULATEUR_MOT_DE_PASSE"));
            BlockingQueue<String> mesures = new LinkedBlockingQueue<>(), recues = new LinkedBlockingQueue<>(),
                accusees = new LinkedBlockingQueue<>();
            telemetrie.subscribe("porteurs/+/telemetry", 1, (topic, message) -> mesures.add(topic));
            sou.subscribe("porteurs/TN-SOU-001/commandes", 1, (topic, message) -> recues.add(topic));
            commandes.subscribe("porteurs/+/commandes/ack", 1, (topic, message) -> accusees.add(topic));
            sou.publish("porteurs/TN-SOU-001/telemetry", "{}".getBytes(), 1, false);
            assertEquals("porteurs/TN-SOU-001/telemetry", mesures.poll(3, TimeUnit.SECONDS));
            sou.publish("porteurs/TN-SFX-002/telemetry", "{}".getBytes(), 1, false);
            assertNull(mesures.poll(600, TimeUnit.MILLISECONDS), "Une publication pour un autre Porteur doit être bloquée");
            commandes.publish("porteurs/TN-SOU-001/commandes", "{}".getBytes(), 1, false);
            assertNotNull(recues.poll(3, TimeUnit.SECONDS));
            sou.publish("porteurs/TN-SOU-001/commandes/ack", "{}".getBytes(), 1, false);
            assertNotNull(accusees.poll(3, TimeUnit.SECONDS));
            assertThrows(MqttException.class, () -> {
                try (MqttClient intrus = connecter("TN-SFX-002", second)) {
                    intrus.subscribe("porteurs/TN-SOU-001/commandes", 1);
                }
            });
            // Le compte de service du simulateur n'a aucun droit sur les données des Porteurs.
            simulateur.publish("porteurs/TN-SOU-001/telemetry", "{}".getBytes(), 1, false);
            assertNull(mesures.poll(600, TimeUnit.MILLISECONDS));
            administration.supprimer("TN-SOU-001");
            assertThrows(MqttException.class, () -> connecter("TN-SOU-001", premier));
        } finally {
            fermer(sou); fermer(sfx); fermer(telemetrie); fermer(commandes); fermer(simulateur);
            administration.supprimer("TN-SOU-001"); administration.supprimer("TN-SFX-002");
        }
    }
}
