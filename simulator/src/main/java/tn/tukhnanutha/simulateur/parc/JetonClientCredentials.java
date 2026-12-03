package tn.tukhnanutha.simulateur.parc;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.simulateur.config.SecuriteProperties;

import java.time.Instant;

/**
 * Jeton du compte de service « simulateur » (flux client_credentials de Keycloak), gardé en cache
 * jusqu'à 30 s avant son expiration. Les erreurs remontent en RestClientException.
 */
@Component
public class JetonClientCredentials implements FournisseurJeton {

    private static final Logger log = LoggerFactory.getLogger(JetonClientCredentials.class);
    private static final long MARGE_S = 30;

    private final RestClient http;
    private final SecuriteProperties proprietes;
    private String jeton;
    private Instant valableJusqua = Instant.EPOCH;

    record ReponseJeton(@JsonProperty("access_token") String accessToken, @JsonProperty("expires_in") long expiresIn) {
    }

    public JetonClientCredentials(RestClient.Builder builder, SecuriteProperties proprietes) {
        this.http = builder.build();
        this.proprietes = proprietes;
    }

    @Override
    public synchronized String jeton() {
        if (jeton == null || !Instant.now().isBefore(valableJusqua)) {
            var formulaire = new LinkedMultiValueMap<String, String>();
            formulaire.add("grant_type", "client_credentials");
            formulaire.add("client_id", proprietes.clientId());
            formulaire.add("client_secret", proprietes.clientSecret());
            ReponseJeton reponse = http.post().uri(proprietes.tokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formulaire)
                    .retrieve()
                    .body(ReponseJeton.class);
            if (reponse == null || reponse.accessToken() == null) {
                throw new IllegalStateException("Réponse de Keycloak sans jeton");
            }
            jeton = reponse.accessToken();
            valableJusqua = Instant.now().plusSeconds(Math.max(0, reponse.expiresIn() - MARGE_S));
            log.debug("Nouveau jeton du compte de service, valable {} s", reponse.expiresIn());
        }
        return jeton;
    }

    @Override
    public synchronized void invalider() {
        jeton = null;
    }
}
