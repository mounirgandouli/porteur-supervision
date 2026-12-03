package tn.tukhnanutha.incidents.service;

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
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.kafka.AlerteRecue;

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
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Vrai serveur, vrai client STOMP et vrais jetons signés (clé RSA générée pour le test) : la poignée de main exige un
 * jeton, et chaque utilisateur ne reçoit que les incidents de son périmètre, dans leur version restreinte.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({ConfigTestIncidents.class, WebSocketIncidentsTest.DecodeurDeTest.class})
class WebSocketIncidentsTest {

    private static final KeyPair CLES = genererCles();
    private static final String EMETTEUR = "http://localhost:8180/realms/tukhnanutha";
    private static final AtomicLong SEQUENCE = new AtomicLong(9000);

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
    @Autowired IncidentService service;
    @Autowired IncidentRepository incidents;
    @Autowired HorlogeReglable horloge;
    @Autowired tn.tukhnanutha.incidents.notification.ServiceEscalade escalade;
    @Autowired tn.tukhnanutha.incidents.depot.NotificationCourrielRepository notifications;
    @Autowired ServiceSla sla;
    @Autowired SimpleBrokerMessageHandler courtier;
    @Autowired SimpUserRegistry utilisateurs;

    private final List<WebSocketStompClient> clients = new ArrayList<>();

    @BeforeEach
    void preparer() {
        notifications.deleteAll();
        incidents.deleteAll();
        horloge.regler(ConfigTestIncidents.DEPART);
        sla.initialiser();
        sla.modifier(tn.tukhnanutha.incidents.domaine.Priorite.CRITIQUE, new tn.tukhnanutha.incidents.domaine.DelaisSla(15, 240));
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

    static String jeton(String login, String role, String filiale) throws Exception {
        var claims = new JWTClaimsSet.Builder()
                .issuer(EMETTEUR).subject(login).audience("supervision-api")
                .claim("preferred_username", login)
                .claim("realm_access", Map.of("roles", List.of(role)))
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)));
        if (filiale != null) {
            claims.claim("filiale", filiale);
        }
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        jwt.sign(new RSASSASigner(CLES.getPrivate()));
        return jwt.serialize();
    }

    /** Se connecte comme le frontend (jeton dans l'URL) et s'abonne à sa file personnelle. */
    private java.util.Set<String> sessionsConnues() {
        return utilisateurs.getUsers().stream().flatMap(u -> u.getSessions().stream()).map(SimpSession::getId)
                .collect(java.util.stream.Collectors.toSet());
    }

    /**
     * L'abonnement STOMP est asynchrone : tant que le broker ne l'a pas enregistré, un message diffusé est perdu
     * (cause des échecs intermittents, masquée par une pause fixe de 300 ms). On attend donc qu'une nouvelle session
     * ait son abonnement /user/queue/incidents ET que le registre d'abonnements du broker contienne la destination traduite.
     */
    private void attendreAbonnement(java.util.Set<String> avant) throws InterruptedException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (true) {
            for (SimpSession session : utilisateurs.getUsers().stream().flatMap(u -> u.getSessions().stream()).toList()) {
                if (avant.contains(session.getId())
                        || session.getSubscriptions().stream().noneMatch(a -> "/user/queue/incidents".equals(a.getDestination()))) {
                    continue;
                }
                var entete = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
                entete.setDestination("/queue/incidents-user" + session.getId());
                var sonde = MessageBuilder.createMessage(new byte[0], entete.getMessageHeaders());
                if (!courtier.getSubscriptionRegistry().findSubscriptions(sonde).isEmpty()) {
                    return;
                }
            }
            org.junit.jupiter.api.Assertions.assertTrue(System.nanoTime() < limite, "abonnement non enregistré par le broker");
            Thread.sleep(20);
        }
    }

    @SuppressWarnings("unchecked")
    private BlockingQueue<Map<String, Object>> ecouter(String jeton) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        clients.add(client);
        String url = "ws://localhost:" + port + "/ws/incidents" + (jeton == null ? "" : "?access_token=" + jeton);
        var avant = sessionsConnues();
        StompSession session = client.connectAsync(url, new StompSessionHandlerAdapter() {
        }).get(5, TimeUnit.SECONDS);
        BlockingQueue<Map<String, Object>> recus = new LinkedBlockingQueue<>();
        session.subscribe("/user/queue/incidents", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                recus.add((Map<String, Object>) payload);
            }
        });
        attendreAbonnement(avant);
        return recus;
    }

    private void alerte(String porteur, String metrique, Severite severite, String message) {
        service.traiterAlerte(new AlerteRecue(SEQUENCE.incrementAndGet(), porteur, "Règle " + metrique, metrique, severite,
                StatutAlerte.OUVERTE, message, horloge.instant(), null, TypeAlerte.REGLE));
    }

    @Test
    void laConnexionSansJetonEstRefusee() {
        assertThrows(ExecutionException.class, () -> ecouter(null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void chacunNeRecoitQueLesIncidentsDeSonPerimetre() throws Exception {
        var operateur = ecouter(jeton("operateur", "OPERATEUR", null));
        var tpub = ecouter(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB"));
        var sphair = ecouter(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR"));

        alerte("TN-SOU-001", "ECRAN_ACTIF", Severite.MAJEURE, "Écran éteint");

        Map<String, Object> pourOperateur = operateur.poll(5, TimeUnit.SECONDS);
        assertNotNull(pourOperateur);
        assertEquals("INCIDENT", pourOperateur.get("type"));
        Map<String, Object> incident = (Map<String, Object>) pourOperateur.get("incident");
        assertEquals("HAUTE", incident.get("priorite"));
        assertEquals("TN-SOU-001", incident.get("porteurCode"));

        assertNotNull(tpub.poll(5, TimeUnit.SECONDS));
        assertNull(sphair.poll(1, TimeUnit.SECONDS), "SPH-AIR ne voit pas un incident d'écran");
    }

    @Test
    @SuppressWarnings("unchecked")
    void leResponsableRecoitLaVersionRestreinteDeLIncident() throws Exception {
        var sphair = ecouter(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR"));
        alerte("TN-SOU-001", "ECRAN_ACTIF", Severite.MAJEURE, "Écran éteint");
        alerte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE, "Batterie à 8 %");

        Map<String, Object> message = sphair.poll(5, TimeUnit.SECONDS);
        assertNotNull(message);
        Map<String, Object> incident = (Map<String, Object>) message.get("incident");
        List<Map<String, Object>> alertes = (List<Map<String, Object>>) incident.get("alertes");
        assertEquals(1, alertes.size());
        assertEquals("BATTERIE_PCT", alertes.get(0).get("metrique"));
        assertEquals(false, message.toString().contains("Écran éteint"));
    }

    /** Premier message du type demandé reçu dans les 5 s (les autres messages sont lus et ignorés), ou null. */
    private static Map<String, Object> attendre(BlockingQueue<Map<String, Object>> file, String type) throws InterruptedException {
        long fin = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < fin) {
            Map<String, Object> message = file.poll(200, TimeUnit.MILLISECONDS);
            if (message != null && type.equals(message.get("type"))) {
                return message;
            }
        }
        return null;
    }

    /** Vrai si aucun message de ce type n'arrive pendant 1,5 s. */
    private static boolean aucun(BlockingQueue<Map<String, Object>> file, String type) throws InterruptedException {
        long fin = System.currentTimeMillis() + 1500;
        while (System.currentTimeMillis() < fin) {
            Map<String, Object> message = file.poll(200, TimeUnit.MILLISECONDS);
            if (message != null && type.equals(message.get("type"))) {
                return false;
            }
        }
        return true;
    }

    @Test
    @SuppressWarnings("unchecked")
    void lesNotificationsDEscaladeNeVontQuAuxDestinatairesDuPalier() throws Exception {
        var operateur = ecouter(jeton("operateur", "OPERATEUR", null));
        var tpot = ecouter(jeton("resp.tpot", "RESPONSABLE_FILIALE", "TPOT"));
        var direction = ecouter(jeton("direction", "DIRECTION", null));
        var tpub = ecouter(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB"));
        alerte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE, "Batterie à 8 %");

        // rappel à 10 min : opérateurs seulement
        horloge.avancer(java.time.Duration.ofMinutes(11));
        escalade.executer();
        Map<String, Object> rappel = attendre(operateur, "RAPPEL");
        assertNotNull(rappel);
        assertEquals(true, rappel.get("message").toString().startsWith("Rappel : l'incident"));
        assertEquals(true, aucun(tpot, "RAPPEL"));
        assertEquals(true, aucun(direction, "RAPPEL"));

        // escalade 1 : responsable TPOT seulement (pas le responsable TPUB, pas la Direction, pas les opérateurs)
        horloge.avancer(java.time.Duration.ofMinutes(5));
        escalade.executer();
        Map<String, Object> niveau1 = attendre(tpot, "ESCALADE_1");
        assertNotNull(niveau1);
        assertEquals("BATTERIE_PCT", ((List<Map<String, Object>>) ((Map<String, Object>) niveau1.get("incident")).get("alertes")).get(0).get("metrique"));
        assertEquals(true, aucun(operateur, "ESCALADE_1"));
        assertEquals(true, aucun(direction, "ESCALADE_1"));
        assertEquals(true, aucun(tpub, "ESCALADE_1"));

        // escalade 2 : Direction seulement
        horloge.avancer(java.time.Duration.ofHours(4));
        escalade.executer();
        assertNotNull(attendre(direction, "ESCALADE_2"));
        assertEquals(true, aucun(operateur, "ESCALADE_2"));
        assertEquals(true, aucun(tpot, "ESCALADE_2"));
    }
}
