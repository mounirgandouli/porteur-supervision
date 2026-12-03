package tn.tukhnanutha.simulateur.parc;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.simulateur.config.SecuriteProperties;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class JetonClientCredentialsTest {

    private static final String KEYCLOAK = "http://keycloak/realms/tukhnanutha/protocol/openid-connect/token";

    @Test
    void leJetonEstDemandeUneFoisPuisGardeEnCacheEtRedemandeApresInvalidation() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer keycloak = MockRestServiceServer.bindTo(builder).build();
        var jetons = new JetonClientCredentials(builder, new SecuriteProperties(KEYCLOAK, "simulateur", "secret"));

        keycloak.expect(once(), requestTo(KEYCLOAK))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("grant_type=client_credentials")))
                .andExpect(content().string(containsString("client_id=simulateur")))
                .andExpect(content().string(containsString("client_secret=secret")))
                .andRespond(withSuccess("{\"access_token\":\"jeton-1\",\"expires_in\":300}", MediaType.APPLICATION_JSON));
        keycloak.expect(once(), requestTo(KEYCLOAK))
                .andRespond(withSuccess("{\"access_token\":\"jeton-2\",\"expires_in\":300}", MediaType.APPLICATION_JSON));

        assertEquals("jeton-1", jetons.jeton());
        assertEquals("jeton-1", jetons.jeton(), "gardé en cache");
        jetons.invalider();
        assertEquals("jeton-2", jetons.jeton(), "redemandé après invalidation");
        keycloak.verify();
    }

    @Test
    void unJetonPresqueExpireEstRenouvele() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer keycloak = MockRestServiceServer.bindTo(builder).build();
        var jetons = new JetonClientCredentials(builder, new SecuriteProperties(KEYCLOAK, "simulateur", "secret"));
        // durée inférieure à la marge de 30 s : à renouveler dès l'appel suivant
        keycloak.expect(once(), requestTo(KEYCLOAK))
                .andRespond(withSuccess("{\"access_token\":\"court\",\"expires_in\":20}", MediaType.APPLICATION_JSON));
        keycloak.expect(once(), requestTo(KEYCLOAK))
                .andRespond(withSuccess("{\"access_token\":\"neuf\",\"expires_in\":300}", MediaType.APPLICATION_JSON));

        assertEquals("court", jetons.jeton());
        assertEquals("neuf", jetons.jeton());
        keycloak.verify();
    }
}
