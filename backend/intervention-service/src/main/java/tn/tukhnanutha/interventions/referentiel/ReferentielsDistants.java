package tn.tukhnanutha.interventions.referentiel;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tn.tukhnanutha.interventions.InterventionsProperties;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Appels REST aux services Parc, Utilisateurs, Alertes et Commandes, avec le jeton de l'utilisateur. */
@Component
public class ReferentielsDistants implements Referentiels {

    private final RestClient parc;
    private final RestClient utilisateurs;
    private final RestClient alertes;
    private final RestClient commandes;

    public ReferentielsDistants(RestClient.Builder builder, InterventionsProperties proprietes) {
        this.parc = builder.clone().baseUrl(proprietes.parcUrl()).build();
        this.utilisateurs = builder.clone().baseUrl(proprietes.utilisateursUrl()).build();
        this.alertes = builder.clone().baseUrl(proprietes.alertesUrl()).build();
        this.commandes = builder.clone().baseUrl(proprietes.commandesUrl()).build();
    }

    @Override
    public Optional<FicheParc> porteur(String code, String jeton) {
        return lire("Parc", () -> parc.get().uri("/api/parc/porteurs/{code}", code)
                .header("Authorization", "Bearer " + jeton).retrieve().body(FicheParc.class));
    }

    @Override
    public List<Technicien> techniciens(String jeton) {
        return appeler("Utilisateurs", () -> utilisateurs.get().uri("/api/utilisateurs/techniciens")
                .header("Authorization", "Bearer " + jeton)
                .retrieve()
                .body(new ParameterizedTypeReference<List<Technicien>>() {
                }));
    }

    @Override
    public Optional<AlerteLiee> alerte(Long id, String jeton) {
        return lire("Alertes", () -> alertes.get().uri("/api/alertes/{id}", id)
                .header("Authorization", "Bearer " + jeton).retrieve().body(AlerteLiee.class));
    }

    @Override
    public Optional<CommandeLiee> commande(Long id, String jeton) {
        return lire("Commandes", () -> commandes.get().uri("/api/commandes/{id}", id)
                .header("Authorization", "Bearer " + jeton).retrieve().body(CommandeLiee.class));
    }

    private static <T> Optional<T> lire(String service, Supplier<T> appel) {
        try {
            return Optional.ofNullable(appeler(service, appel));
        } catch (ServiceIndisponibleException e) {
            if (e.getCause() instanceof HttpClientErrorException c && c.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
    }

    private static <T> T appeler(String service, Supplier<T> appel) {
        try {
            return appel.get();
        } catch (HttpClientErrorException e) {
            throw new ServiceIndisponibleException("Service " + service + " : réponse " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            throw new ServiceIndisponibleException("Service " + service + " injoignable : " + e.getMessage(), e);
        }
    }
}
