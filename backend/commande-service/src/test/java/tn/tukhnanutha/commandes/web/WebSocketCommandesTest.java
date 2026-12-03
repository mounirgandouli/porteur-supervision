package tn.tukhnanutha.commandes.web;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tn.tukhnanutha.commandes.depot.CommandeRepository;
import tn.tukhnanutha.commandes.domaine.TypeCommande;
import tn.tukhnanutha.commandes.dto.DemandeCommande;
import tn.tukhnanutha.commandes.mqtt.AccuseCommande;
import tn.tukhnanutha.commandes.service.CommandeService;

import java.lang.reflect.Type;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Suivi en temps réel : vrai serveur, vrai client STOMP sur /ws/commandes, vrais jetons signés. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({ConfigTestCommandes.class, WebSocketCommandesTest.DecodeurDeTest.class})
class WebSocketCommandesTest {

    private static final KeyPair CLES = genererCles();

    @TestConfiguration
    static class DecodeurDeTest {
        /** Remplace l'accès aux clés Keycloak : vérifie les jetons signés par CLES. */
        @Bean
        @Primary
        JwtDecoder decodeurDeTest() {
            return NimbusJwtDecoder.withPublicKey((RSAPublicKey) CLES.getPublic()).build();
        }
    }

    @LocalServerPort int port;
    @Autowired CommandeService service;
    @Autowired CommandeRepository depot;
    @Autowired Faux.Etats etats;
    @Autowired Faux.Envoi envoi;
    @Autowired SimpleBrokerMessageHandler courtier;

    private final List<WebSocketStompClient> clients = new ArrayList<>();

    @BeforeEach
    void preparer() {
        depot.deleteAll();
        envoi.vider();
        etats.vider();
        etats.poser("TN-SOU-001", "A", "EN_SERVICE", "EN_SERVICE");
    }

    @AfterEach
    void fermer() {
        clients.forEach(WebSocketStompClient::stop);
    }

    private static KeyPair genererCles() {
        try {
            KeyPairGenerator generateur = KeyPairGenerator.getInstance("RSA");
            generateur.initialize(2048);
            return generateur.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String jeton(String login, String role) throws Exception {
        var claims = new JWTClaimsSet.Builder()
                .issuer("http://localhost:8180/realms/tukhnanutha").subject(login).audience("supervision-api")
                .claim("preferred_username", login).claim("realm_access", Map.of("roles", List.of(role)))
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner(CLES.getPrivate()));
        return jwt.serialize();
    }

    /**
     * L'abonnement STOMP est asynchrone : tant que le broker ne l'a pas enregistré, un message diffusé est perdu
     * (c'était la cause de l'échec intermittent, masquée par une pause fixe de 300 ms). On interroge donc le registre
     * d'abonnements du broker jusqu'à y voir /topic/commandes.
     */
    private void attendreAbonnement() throws InterruptedException {
        var entete = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        entete.setDestination("/topic/commandes");
        var sonde = MessageBuilder.createMessage(new byte[0], entete.getMessageHeaders());
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (courtier.getSubscriptionRegistry().findSubscriptions(sonde).isEmpty()) {
            assertTrue(System.nanoTime() < limite, "abonnement non enregistré par le broker");
            Thread.sleep(20);
        }
    }

    @SuppressWarnings("unchecked")
    private BlockingQueue<Map<String, Object>> ecouter(String jeton) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        clients.add(client);
        String url = "ws://localhost:" + port + "/ws/commandes" + (jeton == null ? "" : "?access_token=" + jeton);
        StompSession session = client.connectAsync(url, new StompSessionHandlerAdapter() {
        }).get(5, TimeUnit.SECONDS);
        BlockingQueue<Map<String, Object>> recus = new LinkedBlockingQueue<>();
        session.subscribe("/topic/commandes", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                recus.add((Map<String, Object>) payload);
            }
        });
        attendreAbonnement();
        return recus;
    }

    @Test
    void chaqueChangementDeStatutEstDiffuse() throws Exception {
        // un technicien n'envoie pas de commande mais suit leur statut
        var recus = ecouter(jeton("technicien", "TECHNICIEN"));

        var commande = service.envoyer(new DemandeCommande("TN-SOU-001", TypeCommande.REDEMARRER_COEUR,
                Map.of("coeur", "ECRAN")), "operateur", "jeton");
        service.recevoirAccuse("TN-SOU-001", new AccuseCommande(commande.id(), "ACCUSEE", "reçue", null));
        service.recevoirAccuse("TN-SOU-001", new AccuseCommande(commande.id(), "EXECUTEE", "Écran redémarré", null));

        List<String> statuts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Map<String, Object> message = recus.poll(5, TimeUnit.SECONDS);
            assertNotNull(message, "message " + (i + 1) + " attendu");
            assertEquals(commande.id().intValue(), ((Number) message.get("id")).intValue());
            statuts.add((String) message.get("statut"));
        }
        assertEquals(List.of("EN_ATTENTE", "ENVOYEE", "ACCUSEE", "EXECUTEE"), statuts);
    }

    @Test
    void sansJetonLaConnexionEstRefusee() {
        assertThrows(ExecutionException.class, () -> ecouter(null));
    }
}
