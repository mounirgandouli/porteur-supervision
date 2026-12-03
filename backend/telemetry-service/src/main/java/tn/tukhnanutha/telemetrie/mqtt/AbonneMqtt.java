package tn.tukhnanutha.telemetrie.mqtt;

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
import org.springframework.stereotype.Component;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * S'abonne aux topics de télémétrie et transmet chaque message au service.
 * Se reconnecte seul si le broker redémarre ou n'est pas encore prêt.
 */
@Component
@ConditionalOnProperty(prefix = "mqtt", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneMqtt implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(AbonneMqtt.class);
    private static final long DELAI_RECONNEXION_S = 5;

    private final MqttProperties proprietes;
    private final TelemetrieService service;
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
    /** Métrique métier « mesures reçues » (Prometheus) ; absente dans les tests unitaires. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private io.micrometer.core.instrument.MeterRegistry metriques;

    public AbonneMqtt(MqttProperties proprietes, TelemetrieService service, ObjectMapper objectMapper) {
        this.proprietes = proprietes;
        this.service = service;
        this.objectMapper = objectMapper;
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
            client.subscribe(proprietes.topicTelemetrie(), proprietes.qos());
            log.info("Abonné à {} sur {}", proprietes.topicTelemetrie(), proprietes.brokerUrl());
        } catch (MqttException e) {
            log.error("Abonnement impossible à {}", proprietes.topicTelemetrie(), e);
        }
    }

    /**
     * Publie un message avec la connexion existante (commandes de démonstration vers le simulateur).
     *
     * @throws IllegalStateException si le broker est injoignable
     */
    public void publier(String topic, String charge) {
        MqttClient courant = client;
        if (courant == null || !courant.isConnected()) {
            throw new IllegalStateException("broker MQTT " + proprietes.brokerUrl() + " non connecté");
        }
        try {
            MqttMessage message = new MqttMessage(charge.getBytes(StandardCharsets.UTF_8));
            message.setQos(proprietes.qos());
            courant.publish(topic, message);
        } catch (MqttException e) {
            throw new IllegalStateException("publication MQTT impossible : " + e.getMessage(), e);
        }
    }

    void traiter(String topic, byte[] charge) {
        try {
            TelemetrieMessage msg = objectMapper.readValue(charge, TelemetrieMessage.class);
            if (msg.porteurCode() == null
                    || !topic.equals(proprietes.topicTelemetrie().replace("+", msg.porteurCode()))) {
                log.warn("Télémétrie rejetée : identité incompatible avec le topic {}", topic);
                return;
            }
            Boolean acceptee = tn.tukhnanutha.telemetrie.service.ReessaiOptimiste.executer(() -> service.enregistrer(msg));
            if (Boolean.TRUE.equals(acceptee) && metriques != null) {
                metriques.counter("supervision.mesures.recues").increment();
            }
        } catch (Exception e) {
            // Ne jamais laisser remonter une exception : Paho couperait la connexion.
            log.warn("Message MQTT illisible ou refusé sur {}", topic);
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
            executeur.execute(AbonneMqtt.this::abonner);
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
            // rien à faire : ce service ne publie pas
        }
    }
}
