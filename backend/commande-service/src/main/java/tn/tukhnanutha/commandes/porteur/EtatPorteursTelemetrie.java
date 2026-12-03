package tn.tukhnanutha.commandes.porteur;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tn.tukhnanutha.commandes.CommandesProperties;
import tn.tukhnanutha.commandes.domaine.EtatPorteur;

import java.util.Optional;

/** GET /api/porteurs/{code} du service Télémétrie, avec le jeton de l'utilisateur. */
@Component
public class EtatPorteursTelemetrie implements EtatPorteurs {

    private final RestClient client;

    public EtatPorteursTelemetrie(RestClient.Builder builder, CommandesProperties proprietes) {
        this.client = builder.baseUrl(proprietes.telemetrieUrl()).build();
    }

    @Override
    public Optional<EtatPorteur> trouver(String code, String jeton) {
        try {
            return Optional.ofNullable(client.get().uri("/api/porteurs/{code}", code)
                    .header("Authorization", "Bearer " + jeton)
                    .retrieve()
                    .body(EtatPorteur.class));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw new ServiceIndisponibleException("Service Télémétrie : réponse " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            throw new ServiceIndisponibleException("Service Télémétrie injoignable : " + e.getMessage(), e);
        }
    }
}
