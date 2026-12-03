package tn.tukhnanutha.telemetrie.web;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Supervision technique : les métriques Prometheus sont servies sur le port de gestion (interne, sans jeton),
 * jamais sur le port applicatif exposé par la gateway.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0",
        "management.prometheus.metrics.export.enabled=true",
        "management.endpoints.web.exposure.include=health,info,prometheus"})
class MetriquesPrometheusTest {

    @LocalServerPort int portApplication;
    @LocalManagementPort int portGestion;

    private HttpResponse<String> appeler(int port) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/actuator/prometheus")).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void lesMetriquesSontServiesSurLePortDeGestionSeulement() throws Exception {
        assertNotEquals(portApplication, portGestion);
        HttpResponse<String> gestion = appeler(portGestion);
        assertEquals(200, gestion.statusCode());
        assertTrue(gestion.body().contains("jvm_memory_used_bytes"));
        assertNotEquals(200, appeler(portApplication).statusCode());
    }
}
