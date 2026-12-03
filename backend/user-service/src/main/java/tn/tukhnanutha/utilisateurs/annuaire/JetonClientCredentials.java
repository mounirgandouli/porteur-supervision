package tn.tukhnanutha.utilisateurs.annuaire;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;

/** Jeton du compte de service « gestion-utilisateurs » (client_credentials), en cache jusqu'à 30 s de son expiration. */
@Component
public class JetonClientCredentials implements FournisseurJeton {

    private static final long MARGE_S = 30;

    private final RestClient http;
    private final AnnuaireProperties proprietes;
    private String jeton;
    private Instant valableJusqua = Instant.EPOCH;

    record ReponseJeton(@JsonProperty("access_token") String accessToken, @JsonProperty("expires_in") long expiresIn) {
    }

    public JetonClientCredentials(RestClient.Builder builder, AnnuaireProperties proprietes) {
        this.http = builder.build();
        this.proprietes = proprietes;
    }

    @Override
    public synchronized String jeton() {
        if (proprietes.clientSecret() == null || proprietes.clientSecret().isBlank()) {
            throw new IllegalStateException("Secret du client gestion-utilisateurs absent : définir "
                    + "GESTION_UTILISATEURS_CLIENT_SECRET (voir .env.example et docs/securite.md).");
        }
        if (jeton == null || !Instant.now().isBefore(valableJusqua)) {
            var formulaire = new LinkedMultiValueMap<String, String>();
            formulaire.add("grant_type", "client_credentials");
            formulaire.add("client_id", proprietes.clientId());
            formulaire.add("client_secret", proprietes.clientSecret());
            ReponseJeton reponse = http.post()
                    .uri(proprietes.url() + "/realms/{realm}/protocol/openid-connect/token", proprietes.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formulaire)
                    .retrieve()
                    .body(ReponseJeton.class);
            if (reponse == null || reponse.accessToken() == null) {
                throw new IllegalStateException("Réponse de Keycloak sans jeton");
            }
            jeton = reponse.accessToken();
            valableJusqua = Instant.now().plusSeconds(Math.max(0, reponse.expiresIn() - MARGE_S));
        }
        return jeton;
    }

    @Override
    public synchronized void invalider() {
        jeton = null;
    }
}
