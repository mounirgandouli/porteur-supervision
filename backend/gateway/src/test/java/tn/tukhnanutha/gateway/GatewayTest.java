package tn.tukhnanutha.gateway;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * La gateway devant trois faux services (mini serveurs HTTP qui répondent avec leur nom et gardent les requêtes) :
 * jeton exigé, routage par préfixe, jeton transmis au service.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"management.server.port=0", "management.prometheus.metrics.export.enabled=true"})
@Import(GatewayTest.DecodeurDeTest.class)
class GatewayTest {

    @Test
    void identifiantsMqttInternesNeSontJamaisRoutes() throws Exception {
        client.get().uri("/interne/mqtt/porteurs/TN-SOU-001")
            .header("Authorization", "Bearer " + jeton()).exchange().expectStatus().isForbidden();
        client.get().uri("/api/parc/interne/mqtt/porteurs/TN-SOU-001")
            .header("Authorization", "Bearer " + jeton()).exchange().expectStatus().isForbidden();
        assertTrue(RECUS.isEmpty());
    }

    private static final KeyPair CLES = genererCles();
    private static final ConcurrentLinkedQueue<String> RECUS = new ConcurrentLinkedQueue<>();
    private static final HttpServer PARC = demarrerFauxService("parc");
    private static final HttpServer ALERTES = demarrerFauxService("alertes");
    private static final HttpServer TELEMETRIE = demarrerFauxService("telemetrie");
    private static final HttpServer UTILISATEURS = demarrerFauxService("utilisateurs");
    private static final HttpServer COMMANDES = demarrerFauxService("commandes");
    private static final HttpServer INTERVENTIONS = demarrerFauxService("interventions");
    private static final HttpServer RAPPORTS = demarrerFauxService("rapports");
    private static final HttpServer IA = demarrerFauxService("ia");
    private static final HttpServer INCIDENTS = demarrerFauxService("incidents");
    private static final HttpServer CAMPAGNES = demarrerFauxService("campagnes");

    @TestConfiguration
    static class DecodeurDeTest {
        @Bean
        @Primary
        ReactiveJwtDecoder decodeurDeTest() {
            return NimbusReactiveJwtDecoder.withPublicKey((RSAPublicKey) CLES.getPublic()).build();
        }
    }

    @DynamicPropertySource
    static void adresses(DynamicPropertyRegistry registre) {
        registre.add("services.parc-url", () -> "http://localhost:" + PARC.getAddress().getPort());
        registre.add("services.alertes-url", () -> "http://localhost:" + ALERTES.getAddress().getPort());
        registre.add("services.telemetrie-url", () -> "http://localhost:" + TELEMETRIE.getAddress().getPort());
        registre.add("services.utilisateurs-url", () -> "http://localhost:" + UTILISATEURS.getAddress().getPort());
        registre.add("services.commandes-url", () -> "http://localhost:" + COMMANDES.getAddress().getPort());
        registre.add("services.interventions-url", () -> "http://localhost:" + INTERVENTIONS.getAddress().getPort());
        registre.add("services.rapports-url", () -> "http://localhost:" + RAPPORTS.getAddress().getPort());
        registre.add("services.ia-url", () -> "http://localhost:" + IA.getAddress().getPort());
        registre.add("services.incidents-url", () -> "http://localhost:" + INCIDENTS.getAddress().getPort());
        registre.add("services.campagnes-url", () -> "http://localhost:" + CAMPAGNES.getAddress().getPort());
    }

    @Autowired WebTestClient client;

    @AfterAll
    static void arreter() {
        PARC.stop(0);
        ALERTES.stop(0);
        TELEMETRIE.stop(0);
        UTILISATEURS.stop(0);
        COMMANDES.stop(0);
        INTERVENTIONS.stop(0);
        RAPPORTS.stop(0);
        IA.stop(0);
        INCIDENTS.stop(0);
        CAMPAGNES.stop(0);
    }

    @BeforeEach
    void vider() {
        RECUS.clear();
    }

    /** Répond 200 en renvoyant son nom, le chemin reçu et l'en-tête Authorization. */
    private static HttpServer demarrerFauxService(String nom) {
        try {
            HttpServer serveur = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            serveur.createContext("/", echange -> {
                String autorisation = echange.getRequestHeaders().getFirst("Authorization");
                String trace = nom + " " + echange.getRequestURI().getPath() + " | "
                        + (autorisation == null ? "sans jeton" : autorisation);
                RECUS.add(trace);
                byte[] corps = trace.getBytes(StandardCharsets.UTF_8);
                echange.sendResponseHeaders(200, corps.length);
                echange.getResponseBody().write(corps);
                echange.close();
            });
            serveur.start();
            return serveur;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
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

    private static String jeton() throws Exception {
        var claims = new JWTClaimsSet.Builder()
                .issuer("http://localhost:8180/realms/tukhnanutha").subject("operateur").audience("supervision-api")
                .claim("preferred_username", "operateur").claim("realm_access", Map.of("roles", List.of("OPERATEUR")))
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner(CLES.getPrivate()));
        return jwt.serialize();
    }

    @Test
    void sansJetonLaGatewayRepond401SansAppelerLesServices() {
        client.get().uri("/api/porteurs").exchange().expectStatus().isUnauthorized();
        client.get().uri("/api/parc/porteurs").exchange().expectStatus().isUnauthorized();
        client.get().uri("/ws").exchange().expectStatus().isUnauthorized();
        assertTrue(RECUS.isEmpty());
    }

    @Test
    void unJetonInvalideEstRefuse() {
        client.get().uri("/api/porteurs").header("Authorization", "Bearer pas.un.jeton").exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void chaquePrefixeVaAuBonServiceAvecLeJeton() throws Exception {
        String jeton = jeton();
        for (var cas : Map.of(
                "/api/parc/porteurs", "parc /api/parc/porteurs",
                "/api/alertes", "alertes /api/alertes",
                "/api/regles/1", "alertes /api/regles/1",
                "/api/porteurs", "telemetrie /api/porteurs",
                "/api/statistiques", "telemetrie /api/statistiques",
                "/api/utilisateurs", "utilisateurs /api/utilisateurs",
                "/api/utilisateurs/abc/desactiver", "utilisateurs /api/utilisateurs/abc/desactiver",
                "/api/commandes", "commandes /api/commandes",
                "/api/interventions", "interventions /api/interventions",
                "/api/interventions/3/terminer", "interventions /api/interventions/3/terminer").entrySet()) {
            String reponse = client.get().uri(cas.getKey()).header("Authorization", "Bearer " + jeton).exchange()
                    .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
            assertEquals(cas.getValue() + " | Bearer " + jeton, reponse, "route de " + cas.getKey());
        }
    }

    @Test
    void lesRapportsVontAuServiceRapports() throws Exception {
        String jeton = jeton();
        for (String chemin : new String[]{"/api/rapports/indicateurs", "/api/rapports/export"}) {
            String reponse = client.get().uri(chemin).header("Authorization", "Bearer " + jeton).exchange()
                    .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
            assertEquals("rapports " + chemin + " | Bearer " + jeton, reponse);
        }
    }

    @Test
    void lesIncidentsVontAuServiceIncidents() throws Exception {
        String jeton = jeton();
        for (String chemin : new String[]{"/api/incidents", "/api/incidents/42", "/api/incidents/sla"}) {
            String reponse = client.get().uri(chemin).header("Authorization", "Bearer " + jeton).exchange()
                    .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
            assertEquals("incidents " + chemin + " | Bearer " + jeton, reponse);
        }
        client.get().uri("/api/incidents").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void lesCampagnesEtAnnonceursVontAuServiceCampagnes() throws Exception {
        String jeton = jeton();
        for (String chemin : new String[]{"/api/campagnes", "/api/campagnes/7/visuel", "/api/annonceurs", "/api/annonceurs/3"}) {
            String reponse = client.get().uri(chemin).header("Authorization", "Bearer " + jeton).exchange()
                    .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
            assertEquals("campagnes " + chemin + " | Bearer " + jeton, reponse);
        }
        client.get().uri("/api/campagnes").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void lIaVaAuServiceIa() throws Exception {
        String jeton = jeton();
        for (String chemin : new String[]{"/api/ia/risques", "/api/ia/porteurs/TN-SOU-001", "/api/ia/modeles"}) {
            String reponse = client.get().uri(chemin).header("Authorization", "Bearer " + jeton).exchange()
                    .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
            assertEquals("ia " + chemin + " | Bearer " + jeton, reponse);
        }
        client.get().uri("/api/ia/risques").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void laDocumentationOpenApiEstServieParLaGatewayVersLeBonServiceEtExigeUnJeton() throws Exception {
        String jeton = jeton();
        String[][] attendus = {{"parc", "/v3/api-docs"}, {"telemetrie", "/v3/api-docs"}, {"alertes", "/v3/api-docs"},
                {"utilisateurs", "/v3/api-docs"}, {"commandes", "/v3/api-docs"}, {"interventions", "/v3/api-docs"},
                {"rapports", "/v3/api-docs"}, {"incidents", "/v3/api-docs"}, {"campagnes", "/v3/api-docs"},
                {"ia", "/api/ia/openapi.json"}};
        for (String[] a : attendus) {
            String reponse = client.get().uri("/api/docs/" + a[0]).header("Authorization", "Bearer " + jeton).exchange()
                    .expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
            assertEquals(a[0] + " " + a[1] + " | Bearer " + jeton, reponse, "/api/docs/" + a[0]);
            client.get().uri("/api/docs/" + a[0]).exchange().expectStatus().isUnauthorized();
        }
    }

    @Test
    void leJetonDansLUrlNEstAccepteQuePourLeWebSocket() throws Exception {
        String jeton = jeton();
        client.get().uri("/api/porteurs?access_token=" + jeton).exchange().expectStatus().isUnauthorized();
        client.get().uri("/ws?access_token=" + jeton).exchange().expectStatus().isOk();
        assertEquals("alertes /ws | sans jeton", RECUS.poll(), "le jeton reste dans l'URL pour le service Alertes");
        client.get().uri("/ws/commandes?access_token=" + jeton).exchange().expectStatus().isOk();
        assertEquals("commandes /ws/commandes | sans jeton", RECUS.poll(), "suivi des commandes : service Commandes");
        client.get().uri("/api/commandes?access_token=" + jeton).exchange().expectStatus().isUnauthorized();
    }

    @org.springframework.boot.test.web.server.LocalManagementPort
    int portGestion;

    @Test
    void laSanteEtLesMetriquesSontSurLePortDeGestionSeulement() throws Exception {
        WebTestClient gestion = WebTestClient.bindToServer().baseUrl("http://localhost:" + portGestion).build();
        gestion.get().uri("/actuator/health").exchange().expectStatus().isOk();
        gestion.get().uri("/actuator/prometheus").exchange().expectStatus().isOk();
        // sur le port applicatif (celui que publie Docker) : ni santé, ni métriques, ni routage vers un service, avec ou sans jeton
        for (String chemin : List.of("/actuator/prometheus", "/actuator/health", "/actuator/metrics", "/actuator/env")) {
            client.get().uri(chemin).exchange().expectStatus().value(code -> assertTrue(code == 401 || code == 403 || code == 404, chemin));
            client.get().uri(chemin).header("Authorization", "Bearer " + jeton()).exchange()
                .expectStatus().value(code -> assertTrue(code == 403 || code == 404, chemin));
        }
        assertTrue(RECUS.isEmpty(), "aucune requête /actuator ne doit atteindre un service");
    }
}
