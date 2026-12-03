package tn.tukhnanutha.commandes.mqtt;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.commandes.service.CommandeService;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Client MQTT du service : publie les commandes sur « porteurs/{code}/commandes » (QoS 1) et écoute les réponses
 * sur « porteurs/+/commandes/ack ». Se reconnecte et se réabonne seul ; aucune exception ne sort du rappel Paho.
 */
@Component
@ConditionalOnProperty(prefix = "mqtt", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ClientMqttCommandes implements EnvoiCommandes, SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ClientMqttCommandes.class);
    private static final long DELAI_RECONNEXION_S = 5;

    private final MqttProperties proprietes;
    private final CommandeService service;
    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService executeur = Executors.newSingleThreadScheduledExecutor();

    private volatile boolean actif;
    @org.springframework.beans.factory.annotation.Value("${mqtt.utilisateur}")
    private String utilisateur;
    @org.springframework.beans.factory.annotation.Value("${mqtt.mot-de-passe}")
    private String motDePasse;
    @org.springframework.beans.factory.annotation.Value("${mqtt.ca-fichier:}")
    private String caFichier = "";
    private MqttClient client;

    /** @param service paresseux : le service dépend lui-même de l'envoi (EnvoiCommandes) */
    public ClientMqttCommandes(MqttProperties proprietes, @Lazy CommandeService service, ObjectMapper objectMapper) {
        this.proprietes = proprietes;
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @Override
    public void envoyer(String porteurCode, MessageCommande commande) {
        MqttClient courant = client;
        if (courant == null || !courant.isConnected()) {
            throw new IllegalStateException("broker MQTT " + proprietes.brokerUrl() + " non connecté");
        }
        try {
            MqttMessage message = new MqttMessage(objectMapper.writeValueAsString(commande).getBytes(StandardCharsets.UTF_8));
            message.setQos(proprietes.qos());
            courant.publish(proprietes.topicCommandes().replace("{code}", porteurCode), message);
        } catch (JsonProcessingException | MqttException e) {
            throw new IllegalStateException("publication MQTT impossible : " + e.getMessage(), e);
        }
    }

    @Override
    public void start() {
        if (motDePasse == null || motDePasse.isBlank()) {
            throw new IllegalStateException("Mot de passe MQTT absent : définir MQTT_MOT_DE_PASSE (compte de service ; "
                    + "voir docs/mqtt.md, « Développement sans Compose »).");
        }
        actif = true;
        executeur.execute(this::connecter);
    }

    private void connecter() {
        if (!actif) {
            return;
        }
        try {
            if (client == null) {
                client = new MqttClient(proprietes.brokerUrl(), proprietes.clientId(), new MemoryPersistence());
                client.setCallback(new Rappel());
            }
            MqttConnectOptions options = new MqttConnectOptions();
            options.setUserName(utilisateur);
            options.setPassword(motDePasse.toCharArray());
            options.setAutomaticReconnect(true);
            options.setCleanSession(true);
            options.setConnectionTimeout(5);
            if (caFichier != null && !caFichier.isBlank()) options.setSocketFactory(FabriqueTls.depuis(caFichier));
            client.connect(options);
        } catch (MqttException e) {
            log.warn("Broker MQTT {} injoignable ({}), nouvel essai dans {} s",
                    proprietes.brokerUrl(), e.getMessage(), DELAI_RECONNEXION_S);
            executeur.schedule(this::connecter, DELAI_RECONNEXION_S, TimeUnit.SECONDS);
        }
    }

    private void abonner() {
        try {
            client.subscribe(proprietes.topicAccuses(), proprietes.qos());
            log.info("Abonné à {} sur {}", proprietes.topicAccuses(), proprietes.brokerUrl());
        } catch (MqttException e) {
            log.error("Abonnement impossible à {}", proprietes.topicAccuses(), e);
        }
    }

    /**
     * Anti-usurpation : le code du topic (identité authentifiée par l'ACL du broker) doit être celui du Porteur de la
     * commande ; CommandeService ignore tout accusé venant d'un autre Porteur. Un topic mal formé est rejeté.
     */
    public void traiter(String topic, byte[] charge) {
        try {
            String[] segments = topic.split("/", -1);
            if (segments.length != 4 || !"porteurs".equals(segments[0]) || segments[1].isBlank()
                    || !"commandes".equals(segments[2]) || !"ack".equals(segments[3])) {
                log.warn("Accusé MQTT rejeté : topic inattendu");
                return;
            }
            service.recevoirAccuse(segments[1], objectMapper.readValue(charge, AccuseCommande.class));
        } catch (Exception e) {
            // Ne jamais laisser remonter une exception : Paho couperait la connexion.
            log.warn("Accusé MQTT illisible ou refusé sur {}", topic);
        }
    }

    @Override
    public void stop() {
        actif = false;
        executeur.shutdownNow();
        try {
            if (client != null && client.isConnected()) {
                client.disconnect();
            }
        } catch (MqttException e) {
            log.debug("Erreur à la déconnexion", e);
        }
    }

    @Override
    public boolean isRunning() {
        return actif;
    }

    private class Rappel implements MqttCallbackExtended {

        @Override
        public void connectComplete(boolean reconnexion, String serveur) {
            log.info("{} au broker {}", reconnexion ? "Reconnecté" : "Connecté", serveur);
            // L'abonnement est fait hors du thread de rappel de Paho pour éviter tout blocage.
            executeur.execute(ClientMqttCommandes.this::abonner);
        }

        @Override
        public void connectionLost(Throwable cause) {
            log.warn("Connexion MQTT perdue : {}", cause == null ? "cause inconnue" : cause.getMessage());
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            traiter(topic, message.getPayload());
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            // QoS 1 : le broker a reçu la commande ; l'accusé du Porteur arrive séparément
        }
    }
}
