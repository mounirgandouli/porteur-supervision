package tn.tukhnanutha.parc.mqtt;

import com.fasterxml.jackson.databind.*;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.*;

/**
 * Administration du broker par dynamic-security sur UNE connexion réutilisée (rouverte si elle tombe), les requêtes
 * étant corrélées par {@code correlationData}. Les commandes et les réponses ne sont jamais journalisées.
 */
@Component
@ConditionalOnProperty(name = "mqtt.provisionnement.enabled", havingValue = "true", matchIfMissing = true)
public class AdministrationDynamique implements AdministrationMqtt {
    private static final String TOPIC = "$CONTROL/dynamic-security/v1";
    private static final String TOPIC_REPONSE = TOPIC + "/response";
    private final String serveur, utilisateur, motDePasse;
    private final ObjectMapper json;
    private final MqttConnectOptions options = new MqttConnectOptions();
    private final ConcurrentMap<String, CompletableFuture<JsonNode>> attentes = new ConcurrentHashMap<>();
    private MqttClient client;

    @Autowired
    public AdministrationDynamique(@Value("${mqtt.provisionnement.broker-url}") String serveur,
            @Value("${mqtt.provisionnement.utilisateur}") String utilisateur,
            @Value("${mqtt.provisionnement.mot-de-passe:}") String motDePasse,
            @Value("${mqtt.provisionnement.ca-fichier:}") String caFichier, ObjectMapper json) {
        if (motDePasse == null || motDePasse.isBlank()) {
            throw new IllegalStateException("Mot de passe MQTT du parc-service absent : définir MQTT_PARC_MOT_DE_PASSE "
                    + "(infra/mosquitto/generer-secrets.ps1 crée .env ; le charger avant mvn spring-boot:run, "
                    + "voir docs/mqtt.md).");
        }
        this.serveur = serveur; this.utilisateur = utilisateur; this.motDePasse = motDePasse; this.json = json;
        if (caFichier != null && !caFichier.isBlank()) {
            options.setSocketFactory(FabriqueTls.depuis(caFichier));
        }
    }

    /** Constructeur pour les tests contre un broker réel (tcp). */
    public AdministrationDynamique(String serveur, String utilisateur, String motDePasse, ObjectMapper json) {
        this(serveur, utilisateur, motDePasse, "", json);
    }

    @Override
    public void assurer(String code, String secret) {
        // Aucune empreinte du secret n'est écrite sur le broker : le mot de passe est simplement réaligné.
        // Cas courant (compte existant) : une seule commande ; sinon création.
        Map<String, Object> corps = Map.of("username", code, "password", secret,
                "roles", List.of(Map.of("rolename", "porteur", "priority", 1)));
        JsonNode retour = commande(avec("modifyClient", corps));
        if (!retour.has("error")) return;
        if (!"Client not found".equals(retour.path("error").asText())) throw new BrokerIndisponibleException();
        commandeVerifiee(avec("createClient", corps));
    }

    private static Map<String, Object> avec(String commande, Map<String, Object> corps) {
        Map<String, Object> demande = new HashMap<>(corps);
        demande.put("command", commande);
        return demande;
    }

    @Override
    public void supprimer(String code) {
        JsonNode resultat = commande(Map.of("command", "getClient", "username", code));
        if (!resultat.has("error")) commandeVerifiee(Map.of("command", "deleteClient", "username", code));
        else if (!"Client not found".equals(resultat.path("error").asText())) throw new BrokerIndisponibleException();
    }

    @Override
    public Set<String> lister() {
        JsonNode resultat = commande(Map.of("command", "listClients", "verbose", false, "count", -1, "offset", 0));
        if (resultat.has("error")) throw new BrokerIndisponibleException();
        Set<String> noms = new HashSet<>();
        resultat.path("data").path("clients").forEach(n -> noms.add(n.asText()));
        return noms;
    }

    @Override
    public void resynchroniserRoles() {
        JsonNode definition;
        try (InputStream in = getClass().getResourceAsStream("/mqtt/roles.json")) {
            definition = json.readTree(in);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Définition des rôles MQTT illisible");
        }
        for (JsonNode role : definition.path("roles")) {
            String nom = role.path("rolename").asText();
            JsonNode actuel = commande(Map.of("command", "getRole", "rolename", nom));
            if (actuel.has("error")) {
                if (!actuel.path("error").asText().toLowerCase(Locale.ROOT).contains("not found"))
                    throw new BrokerIndisponibleException();
                commandeVerifiee(Map.of("command", "createRole", "rolename", nom));
                actuel = commande(Map.of("command", "getRole", "rolename", nom));
            }
            // Jamais de « tout retirer puis tout réécrire » : le rôle d'administration perdrait le droit d'écrire sur
            // $CONTROL au milieu de l'opération. On ajoute les ACL manquantes, puis on retire seulement celles en trop.
            Set<String> voulues = new HashSet<>(), presentes = new HashSet<>();
            for (JsonNode acl : role.path("acls")) voulues.add(cleAcl(acl));
            for (JsonNode acl : actuel.path("data").path("role").path("acls")) presentes.add(cleAcl(acl));
            for (JsonNode acl : role.path("acls")) {
                if (presentes.contains(cleAcl(acl))) continue;
                commandeVerifiee(Map.of("command", "addRoleACL", "rolename", nom,
                        "acltype", acl.path("acltype").asText(), "topic", acl.path("topic").asText(),
                        "allow", acl.path("allow").asBoolean(true), "priority", 0));
            }
            for (JsonNode acl : actuel.path("data").path("role").path("acls")) {
                if (voulues.contains(cleAcl(acl))) continue;
                commandeVerifiee(Map.of("command", "removeRoleACL", "rolename", nom,
                        "acltype", acl.path("acltype").asText(), "topic", acl.path("topic").asText()));
            }
        }
        List<Map<String, Object>> acls = new ArrayList<>();
        definition.path("defaultACLAccess").fields()
                .forEachRemaining(e -> acls.add(Map.of("acltype", e.getKey(), "allow", e.getValue().asBoolean())));
        commandeVerifiee(Map.of("command", "setDefaultACLAccess", "acls", acls));
    }

    private static String cleAcl(JsonNode acl) {
        return acl.path("acltype").asText() + "|" + acl.path("topic").asText() + "|" + acl.path("allow").asBoolean(true);
    }

    private void commandeVerifiee(Map<String, Object> demande) {
        if (commande(demande).has("error")) throw new BrokerIndisponibleException();
    }

    private synchronized JsonNode commande(Map<String, Object> demande) {
        String correlation = UUID.randomUUID().toString();
        CompletableFuture<JsonNode> reponse = new CompletableFuture<>();
        attentes.put(correlation, reponse);
        try {
            assurerConnexion();
            Map<String, Object> commande = new HashMap<>(demande);
            commande.put("correlationData", correlation);
            client.publish(TOPIC, json.writeValueAsBytes(Map.of("commands", List.of(commande))), 1, false);
            return reponse.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            fermer(); // la prochaine commande rouvre une connexion saine
            throw new BrokerIndisponibleException();
        } finally {
            attentes.remove(correlation);
        }
    }

    private void assurerConnexion() throws MqttException {
        if (client != null && client.isConnected()) return;
        fermer();
        client = new MqttClient(serveur, "parc-admin-" + UUID.randomUUID(), new MemoryPersistence());
        client.setTimeToWait(5000);
        options.setUserName(utilisateur);
        options.setPassword(motDePasse.toCharArray());
        options.setConnectionTimeout(5);
        options.setCleanSession(true);
        client.connect(options);
        client.subscribe(TOPIC_REPONSE, 1, (topic, message) -> {
            try {
                for (JsonNode retour : json.readTree(message.getPayload()).path("responses")) {
                    var attente = attentes.get(retour.path("correlationData").asText());
                    if (attente != null) attente.complete(retour);
                }
            } catch (Exception ignoree) { /* Aucune charge sensible dans les journaux. */ }
        });
    }

    @PreDestroy
    public synchronized void fermer() {
        if (client == null) return;
        try { if (client.isConnected()) client.disconnectForcibly(0, 1000); client.close(); }
        catch (MqttException ignoree) { /* fermeture au mieux */ }
        client = null;
    }
}
