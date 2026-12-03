package tn.tukhnanutha.alertes.web;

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
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.kafka.MesureRecue;
import tn.tukhnanutha.alertes.service.AlerteService;
import tn.tukhnanutha.alertes.service.InitialisationRegles;
import tn.tukhnanutha.alertes.service.RegistreParc;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Vrai serveur, vrai client STOMP et vrais jetons signés (clé RSA générée pour le test) :
 * la poignée de main exige un jeton, et chaque utilisateur ne reçoit que les alertes de son périmètre.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({ConfigTestAlertes.class, WebSocketAlertesTest.DecodeurDeTest.class})
class WebSocketAlertesTest {

    private static final KeyPair CLES = genererCles();
    private static final String EMETTEUR = "http://localhost:8180/realms/tukhnanutha";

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
    @Autowired AlerteService service;
    @Autowired AlerteRepository alertes;
    @Autowired InitialisationRegles initialisation;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired SimpleBrokerMessageHandler courtier;
    @Autowired SimpUserRegistry utilisateurs;

    private final List<WebSocketStompClient> clients = new ArrayList<>();

    @BeforeEach
    void preparer() {
        alertes.deleteAll();
        initialisation.installerSiVide();
        registre.vider();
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
     * ait son abonnement /user/queue/alertes ET que le registre d'abonnements du broker contienne la destination traduite.
     */
    private void attendreAbonnement(java.util.Set<String> avant) throws InterruptedException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (true) {
            for (SimpSession session : utilisateurs.getUsers().stream().flatMap(u -> u.getSessions().stream()).toList()) {
                if (avant.contains(session.getId())
                        || session.getSubscriptions().stream().noneMatch(a -> "/user/queue/alertes".equals(a.getDestination()))) {
                    continue;
                }
                var entete = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
                entete.setDestination("/queue/alertes-user" + session.getId());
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
        String url = "ws://localhost:" + port + "/ws" + (jeton == null ? "" : "?access_token=" + jeton);
        var avant = sessionsConnues();
        StompSession session = client.connectAsync(url, new StompSessionHandlerAdapter() {
        }).get(5, TimeUnit.SECONDS);
        BlockingQueue<Map<String, Object>> recus = new LinkedBlockingQueue<>();
        session.subscribe("/user/queue/alertes", new StompFrameHandler() {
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

    private void mesure(String code, String type, double batterie, boolean ecran) {
        service.traiterMesure(new MesureRecue(code, type, horloge.instant(), horloge.instant(),
                batterie, 150, 10, 60, ecran, 24));
    }

    @Test
    @SuppressWarnings("unchecked")
    void chacunNeRecoitQueLesAlertesDeSonPerimetre() throws Exception {
        var admin = ecouter(jeton("admin", "ADMIN", null));
        var tpub = ecouter(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB"));

        mesure("TN-WS-001", "B", 12, true);     // batterie : SPH_AIR / AXGEN
        Map<String, Object> pourAdmin = admin.poll(5, TimeUnit.SECONDS);
        assertNotNull(pourAdmin, "l'admin doit recevoir l'alerte batterie");
        assertEquals("NOUVELLE", pourAdmin.get("type"));
        assertEquals("TN-WS-001", ((Map<String, Object>) pourAdmin.get("alerte")).get("porteurCode"));
        assertNull(tpub.poll(1, TimeUnit.SECONDS), "TPUB ne doit pas recevoir une alerte batterie");

        mesure("TN-WS-002", "A", 80, false);    // écran : TPUB
        Map<String, Object> pourTpub = tpub.poll(5, TimeUnit.SECONDS);
        assertNotNull(pourTpub, "TPUB doit recevoir l'alerte écran");
        assertEquals("ECRAN_ACTIF", ((Map<String, Object>) pourTpub.get("alerte")).get("metrique"));
        assertNotNull(admin.poll(5, TimeUnit.SECONDS), "l'admin reçoit aussi l'alerte écran");
    }

    @Test
    void unTechnicienNePeutPasSAbonnerAuxAlertes() {
        assertThrows(ExecutionException.class, () -> ecouter(jeton("technicien", "TECHNICIEN", null)));
    }

    @Test
    void sansJetonLaConnexionEstRefusee() {
        assertThrows(ExecutionException.class, () -> ecouter(null));
    }

    @Test
    void unJetonSigneParUneAutreCleEstRefuse() throws Exception {
        String valide = jeton("admin", "ADMIN", null);
        String falsifie = valide.substring(0, valide.lastIndexOf('.') + 1) + "c2lnbmF0dXJlLWZhdXNzZQ";
        assertThrows(ExecutionException.class, () -> ecouter(falsifie));
    }
}
