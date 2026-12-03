package tn.tukhnanutha.campagnes.commande;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * Appelle le service Commandes avec le jeton du compte de service « campagne-service » (client_credentials, secret
 * dans CAMPAGNES_CLIENT_SECRET, jamais journalisé). Ce compte ne peut qu'envoyer des changements de contenu d'écran.
 */
@Component
public class ClientCommandes implements EnvoiCommandes {

    private static final long MARGE_S = 30;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReponseJeton(@JsonProperty("access_token") String accessToken, @JsonProperty("expires_in") long expiresIn) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReponseCommande(Long id, String statut) {
    }

    private final RestClient http;
    private final String commandesUrl;
    private final String tokenUri;
    private final String clientId;
    private final String clientSecret;
    private final Clock horloge;
    private String jeton;
    private Instant valableJusqua = Instant.EPOCH;

    public ClientCommandes(RestClient.Builder builder, Clock horloge,
                           @Value("${campagnes.commandes.url:http://localhost:8085}") String commandesUrl,
                           @Value("${campagnes.keycloak.token-uri:http://localhost:8180/realms/tukhnanutha/protocol/openid-connect/token}") String tokenUri,
                           @Value("${campagnes.keycloak.client-id:campagne-service}") String clientId,
                           @Value("${campagnes.keycloak.client-secret:}") String clientSecret) {
        var reglages = ClientHttpRequestFactorySettings.DEFAULTS
                .withConnectTimeout(Duration.ofSeconds(3)).withReadTimeout(Duration.ofSeconds(10));
        this.http = builder.requestFactory(ClientHttpRequestFactories.get(reglages)).build();
        this.horloge = horloge;
        this.commandesUrl = commandesUrl;
        this.tokenUri = tokenUri;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    private synchronized String jeton() {
        if (clientSecret == null || clientSecret.isBlank()) {
            throw new IllegalStateException("Secret du client campagne-service absent : définir CAMPAGNES_CLIENT_SECRET "
                    + "(voir .env.example et infra/keycloak/activer-campagnes.sh).");
        }
        if (jeton == null || !horloge.instant().isBefore(valableJusqua)) {
            var formulaire = new LinkedMultiValueMap<String, String>();
            formulaire.add("grant_type", "client_credentials");
            formulaire.add("client_id", clientId);
            formulaire.add("client_secret", clientSecret);
            ReponseJeton r = http.post().uri(tokenUri).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formulaire).retrieve().body(ReponseJeton.class);
            if (r == null || r.accessToken() == null) {
                throw new IllegalStateException("Réponse de Keycloak sans jeton");
            }
            jeton = r.accessToken();
            valableJusqua = horloge.instant().plusSeconds(Math.max(0, r.expiresIn() - MARGE_S));
        }
        return jeton;
    }

    private synchronized void invalider() {
        jeton = null;
    }

    @Override
    public CommandeEnvoyee changerContenu(String porteurCode, String contenuId) {
        try {
            ReponseCommande r = http.post().uri(commandesUrl + "/api/commandes")
                    .header("Authorization", "Bearer " + jeton())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("porteurCode", porteurCode, "type", "CHANGER_CONTENU_ECRAN",
                            "parametres", Map.of("contenuId", contenuId)))
                    .retrieve().body(ReponseCommande.class);
            if (r == null || r.id() == null) {
                throw new CommandesIndisponiblesException("Réponse du service Commandes sans identifiant", null);
            }
            return new CommandeEnvoyee(r.id(), r.statut());
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                invalider();
                throw new CommandesIndisponiblesException("Jeton refusé par le service Commandes", e);
            }
            if (e.getStatusCode().is4xxClientError()) {
                throw new CommandeRefuseeException(detail(e));
            }
            throw new CommandesIndisponiblesException("Service Commandes : " + e.getStatusCode(), e);
        } catch (IllegalStateException | RestClientException e) {
            throw new CommandesIndisponiblesException("Service Commandes injoignable : " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<String> statut(long commandeId) {
        try {
            ReponseCommande r = http.get().uri(commandesUrl + "/api/commandes/" + commandeId)
                    .header("Authorization", "Bearer " + jeton()).retrieve().body(ReponseCommande.class);
            return Optional.ofNullable(r).map(ReponseCommande::statut);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (IllegalStateException | RestClientException e) {
            throw new CommandesIndisponiblesException("Service Commandes injoignable : " + e.getMessage(), e);
        }
    }

    private static String detail(HttpClientErrorException e) {
        String corps = e.getResponseBodyAsString();
        int i = corps.indexOf("\"detail\":\"");
        if (i >= 0) {
            int debut = i + 10;
            int fin = corps.indexOf('"', debut);
            if (fin > debut) {
                return corps.substring(debut, fin);
            }
        }
        return "Commande refusée (" + e.getStatusCode() + ")";
    }
}
