package tn.tukhnanutha.simulateur.mqtt;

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
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.simulateur.MoteurSimulation;
import tn.tukhnanutha.simulateur.config.MqttProperties;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Reçoit les pannes forcées pour les démonstrations (topic « simulateur/pannes »).
 * Client MQTT distinct de celui qui publie la télémétrie ; il se reconnecte et se réabonne seul.
 */
@Component
public class AbonnePannes implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(AbonnePannes.class);
    private static final long DELAI_RECONNEXION_S = 5;

    private final MqttProperties proprietes;
    private final MoteurSimulation moteur;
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

    public AbonnePannes(MqttProperties proprietes, MoteurSimulation moteur, ObjectMapper objectMapper) {
        this.proprietes = proprietes;
        this.moteur = moteur;
        this.objectMapper = objectMapper;
    }

    @Override
    public void start() {
        actif = true;
        executeur.execute(this::connecter);
    }

    private void connecter() {
        if (!actif) {
            return;
        }
        try {
            if (client == null) {
                client = new MqttClient(proprietes.brokerUrl(), proprietes.clientId() + "-pannes", new MemoryPersistence());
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
            log.warn("Broker MQTT {} injoignable pour les pannes forcées ({}), nouvel essai dans {} s",
                    proprietes.brokerUrl(), e.getMessage(), DELAI_RECONNEXION_S);
            executeur.schedule(this::connecter, DELAI_RECONNEXION_S, TimeUnit.SECONDS);
        }
    }

    private void abonner() {
        try {
            client.subscribe(proprietes.topicPannes(), proprietes.qos());
            log.info("En écoute des pannes forcées sur {}", proprietes.topicPannes());
        } catch (MqttException e) {
            log.error("Abonnement impossible à {}", proprietes.topicPannes(), e);
        }
    }

    /** Applique une commande. Ne lève jamais d'exception (Paho couperait la connexion). */
    public void traiter(byte[] charge) {
        try {
            CommandePanne commande = objectMapper.readValue(charge, CommandePanne.class);
            if (commande.porteurCode() == null || commande.panne() == null) {
                log.warn("Commande de panne incomplète ignorée");
                return;
            }
            boolean simule = switch (commande.panne()) {
                case ECHEC_COMMANDE -> moteur.forcerEchecProchaineCommande(commande.porteurCode());
                case DEGRADATION_BATTERIE -> moteur.forcerDegradation(commande.porteurCode(),
                        commande.severiteEffective(), commande.dureeEffective());
                default -> moteur.forcerPanne(commande.porteurCode(), commande.panne().enPanne(),
                        commande.dureeEffective(), commande.severiteEffective());
            };
            if (!simule) {
                log.warn("Panne {} demandée pour {}, qui n'est pas simulé", commande.panne(), commande.porteurCode());
            }
            else {
                log.info("Commande de démonstration appliquée : {} sur {} ({} ; {} envois)", commande.panne(),
                        commande.porteurCode(), commande.severiteEffective(), commande.dureeEffective());
            }
        } catch (Exception e) {
            log.warn("Commande de panne illisible ignorée");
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
            // Session propre : l'abonnement est perdu à chaque reconnexion, on le refait hors du thread de Paho.
            executeur.execute(AbonnePannes.this::abonner);
        }

        @Override
        public void connectionLost(Throwable cause) {
            log.warn("Connexion MQTT des pannes perdue : {}", cause == null ? "cause inconnue" : cause.getMessage());
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            traiter(message.getPayload());
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            // rien à faire : ce client ne publie pas
        }
    }
}
