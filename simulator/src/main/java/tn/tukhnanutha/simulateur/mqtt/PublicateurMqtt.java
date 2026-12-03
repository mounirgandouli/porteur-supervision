package tn.tukhnanutha.simulateur.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.simulateur.config.MqttProperties;
import tn.tukhnanutha.simulateur.modele.FichePorteur;
import tn.tukhnanutha.simulateur.modele.Telemetrie;
import tn.tukhnanutha.simulateur.parc.ClientParc;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

/**
 * Une connexion authentifiée par Porteur, partagée par mesures, commandes et accusés.
 *
 * <p>Aucun verrou global : le tick ne fait jamais d'appel réseau bloquant pour établir une connexion. Un Porteur
 * déconnecté est reconnecté par un petit pool de threads, avec une attente progressive (1 s, 2 s, 4 s… 60 s, plus un
 * aléa) propre à chaque Porteur ; tant que sa connexion n'est pas rétablie il n'envoie rien (comme une coupure
 * réseau). Un broker coupé ne retarde donc aucun autre Porteur.
 */
@Component
public class PublicateurMqtt {
    static final long ATTENTE_MAX_MS = 60_000;
    private static final long ATTENTE_INITIALE_MS = 1_000;

    private final MqttProperties proprietes;
    private final ObjectMapper json;
    private final ClientParc parc;
    private final String caFichier;
    private final Executor connexions;
    private final LongSupplier maintenantMs;
    private final ConcurrentMap<String, Liaison> liaisons = new ConcurrentHashMap<>();
    private volatile Set<String> autorises = Set.of();
    private volatile BiConsumer<String, byte[]> commandes = (topic, charge) -> {};
    private final ExecutorService poolInterne;

    /** État de connexion d'un Porteur : jamais partagé avec un autre. */
    static final class Liaison {
        volatile IMqttClient client;
        volatile long prochaineTentativeMs;
        volatile int echecs;
        final AtomicBoolean enCours = new AtomicBoolean();
    }

    public PublicateurMqtt(MqttProperties proprietes, ObjectMapper json) { this(proprietes, json, null); }

    public PublicateurMqtt(MqttProperties proprietes, ObjectMapper json, ClientParc parc) {
        this(proprietes, json, parc, "");
    }

    @Autowired
    public PublicateurMqtt(MqttProperties proprietes, ObjectMapper json, ClientParc parc,
            @Value("${mqtt.ca-fichier:}") String caFichier) {
        this.proprietes = proprietes; this.json = json; this.parc = parc; this.caFichier = caFichier;
        this.poolInterne = Executors.newFixedThreadPool(8, r -> {
            Thread t = new Thread(r, "mqtt-connexion-porteur");
            t.setDaemon(true);
            return t;
        });
        this.connexions = poolInterne;
        this.maintenantMs = System::currentTimeMillis;
    }

    /** Pour les tests : exécuteur et horloge injectés. */
    PublicateurMqtt(MqttProperties proprietes, ObjectMapper json, ClientParc parc, Executor connexions,
            LongSupplier maintenantMs) {
        this.proprietes = proprietes; this.json = json; this.parc = parc; this.caFichier = "";
        this.connexions = connexions; this.maintenantMs = maintenantMs; this.poolInterne = null;
    }

    public void recevoirCommandes(BiConsumer<String, byte[]> rappel) { commandes = rappel; }

    public void synchroniser(List<FichePorteur> fiches) {
        autorises = new HashSet<>(fiches.stream().filter(f -> !"RETIRE".equals(f.statut())).map(FichePorteur::code).toList());
        liaisons.entrySet().removeIf(e -> {
            if (autorises.contains(e.getKey())) return false;
            fermerClient(e.getValue().client);
            return true;
        });
    }

    public boolean estPret() { return true; }

    /** Connexion prête, ou null : la reconnexion est alors lancée en arrière-plan si son attente est écoulée. */
    private IMqttClient clientPret(String code) {
        if (!autorises.contains(code) || parc == null) return null;
        Liaison liaison = liaisons.computeIfAbsent(code, c -> new Liaison());
        IMqttClient client = liaison.client;
        if (client != null && client.isConnected()) return client;
        if (maintenantMs.getAsLong() >= liaison.prochaineTentativeMs && liaison.enCours.compareAndSet(false, true)) {
            try {
                connexions.execute(() -> reconnecter(code, liaison));
            } catch (RejectedExecutionException e) {
                liaison.enCours.set(false);
            }
        }
        client = liaison.client;
        return client != null && client.isConnected() ? client : null;
    }

    private void reconnecter(String code, Liaison liaison) {
        IMqttClient neuf = null;
        try {
            var acces = parc.identifiantsMqtt(code);
            neuf = creerClient(code);
            neuf.setCallback(new Rappel(code));
            MqttConnectOptions options = new MqttConnectOptions();
            options.setUserName(acces.utilisateur());
            options.setPassword(acces.motDePasse().toCharArray());
            options.setCleanSession(true);
            options.setConnectionTimeout(5);
            if (!caFichier.isBlank()) options.setSocketFactory(FabriqueTls.depuis(caFichier));
            neuf.connect(options);
            neuf.subscribe("porteurs/" + code + "/commandes", proprietes.qos());
            if (!autorises.contains(code)) { // retiré pendant la connexion
                fermerClient(neuf);
                return;
            }
            IMqttClient ancien = liaison.client;
            liaison.client = neuf;
            liaison.echecs = 0;
            liaison.prochaineTentativeMs = 0;
            if (ancien != null) fermerClient(ancien);
        } catch (Exception e) {
            // Une erreur HTTP de provisionnement peut contenir un corps sensible : ne jamais la journaliser.
            fermerClient(neuf);
            liaison.echecs++;
            long attente = attenteMs(liaison.echecs);
            liaison.prochaineTentativeMs = maintenantMs.getAsLong() + attente;
            LoggerFactory.getLogger(getClass()).warn("Connexion MQTT impossible pour {} (essai {}), prochaine tentative dans {} ms",
                    code, liaison.echecs, attente);
        } finally {
            liaison.enCours.set(false);
        }
    }

    /** 1 s, 2 s, 4 s… plafonné à 60 s, avec jusqu'à 20 % d'aléa pour ne pas resynchroniser les Porteurs. */
    static long attenteMs(int echecs) {
        long base = Math.min(ATTENTE_MAX_MS, ATTENTE_INITIALE_MS << Math.min(Math.max(echecs - 1, 0), 10));
        return base + ThreadLocalRandom.current().nextLong(base / 5 + 1);
    }

    public void publier(Telemetrie mesure) {
        String code = mesure.porteurCode();
        envoyer(clientPret(code), code, "porteurs/" + code + "/telemetry", mesure);
    }

    public void accuser(String code, AccuseCommande accuse) {
        Liaison liaison = liaisons.get(code);
        IMqttClient client = liaison == null ? null : liaison.client;
        envoyer(client != null && client.isConnected() ? client : null, code, "porteurs/" + code + "/commandes/ack", accuse);
    }

    IMqttClient creerClient(String code) throws MqttException {
        var client = new MqttClient(proprietes.brokerUrl(), proprietes.clientId() + "-" + code, new MemoryPersistence());
        client.setTimeToWait(5000);
        return client;
    }

    private void envoyer(IMqttClient client, String code, String topic, Object charge) {
        if (client == null) return;
        try {
            client.publish(topic, json.writeValueAsBytes(charge), proprietes.qos(), false);
        } catch (Exception e) {
            LoggerFactory.getLogger(getClass()).warn("Envoi MQTT impossible pour {}", code);
        }
    }

    private void fermerClient(IMqttClient client) {
        if (client == null) return;
        try { if (client.isConnected()) client.disconnectForcibly(0, 1000); client.close(); }
        catch (MqttException ignoree) { /* fermeture au mieux */ }
    }

    private class Rappel implements MqttCallbackExtended {
        private final String code;
        Rappel(String code) { this.code = code; }
        public void connectComplete(boolean reprise, String serveur) {}
        public void connectionLost(Throwable cause) {}
        public void deliveryComplete(IMqttDeliveryToken token) {}
        public void messageArrived(String topic, MqttMessage message) {
            try { commandes.accept(topic, message.getPayload()); }
            catch (RuntimeException e) { LoggerFactory.getLogger(PublicateurMqtt.class).warn("Commande MQTT ignorée pour {}", code); }
        }
    }

    @PreDestroy
    public void fermer() {
        liaisons.values().forEach(l -> fermerClient(l.client));
        liaisons.clear();
        if (poolInterne != null) poolInterne.shutdownNow();
    }
}
