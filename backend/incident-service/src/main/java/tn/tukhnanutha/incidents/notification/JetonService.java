package tn.tukhnanutha.incidents.notification;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.incidents.IncidentsProperties;

import java.time.Clock;
import java.time.Instant;

/**
 * Jeton du compte de service « incident-service » (client_credentials), en cache jusqu'à 30 s de son expiration.
 * Le secret vient de l'environnement (INCIDENTS_CLIENT_SECRET) et n'est jamais journalisé.
 */
@Component
public class JetonService {

    private static final long MARGE_S = 30;

    private final RestClient http;
    private final IncidentsProperties proprietes;
    private final Clock horloge;
    private String jeton;
    private Instant valableJusqua = Instant.EPOCH;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReponseJeton(@JsonProperty("access_token") String accessToken, @JsonProperty("expires_in") long expiresIn) {
    }

    public JetonService(RestClient.Builder builder, IncidentsProperties proprietes, Clock horloge) {
        this.http = builder.build();
        this.proprietes = proprietes;
        this.horloge = horloge;
    }

    public synchronized String jeton() {
        var kc = proprietes.keycloak();
        if (kc == null || kc.clientSecret() == null || kc.clientSecret().isBlank()) {
            throw new IllegalStateException("Secret du client incident-service absent : définir INCIDENTS_CLIENT_SECRET "
                    + "(voir .env.example et infra/keycloak/activer-incidents.sh).");
        }
        if (jeton == null || !horloge.instant().isBefore(valableJusqua)) {
            var formulaire = new LinkedMultiValueMap<String, String>();
            formulaire.add("grant_type", "client_credentials");
            formulaire.add("client_id", kc.clientId());
            formulaire.add("client_secret", kc.clientSecret());
            ReponseJeton reponse = http.post().uri(kc.tokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formulaire)
                    .retrieve()
                    .body(ReponseJeton.class);
            if (reponse == null || reponse.accessToken() == null) {
                throw new IllegalStateException("Réponse de Keycloak sans jeton");
            }
            jeton = reponse.accessToken();
            valableJusqua = horloge.instant().plusSeconds(Math.max(0, reponse.expiresIn() - MARGE_S));
        }
        return jeton;
    }

    public synchronized void invalider() {
        jeton = null;
    }
}
