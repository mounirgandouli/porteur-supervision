package tn.tukhnanutha.simulateur.parc;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.simulateur.config.ParcProperties;
import tn.tukhnanutha.simulateur.modele.FichePorteur;

import java.util.List;

/**
 * Accès à l'API REST du service Parc, avec le jeton du compte de service du simulateur.
 * Les erreurs remontent en RestClientException.
 */
@Component
public class ClientParc {

    private static final ParameterizedTypeReference<List<FichePorteur>> LISTE_FICHES = new ParameterizedTypeReference<>() {
    };

    private final RestClient http;

    public ClientParc(RestClient.Builder builder, ParcProperties proprietes, FournisseurJeton jetons) {
        this.http = builder
                .baseUrl(proprietes.url())
                .requestInterceptor((requete, corps, execution) -> {
                    requete.getHeaders().setBearerAuth(jetons.jeton());
                    var reponse = execution.execute(requete, corps);
                    if (reponse.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                        jetons.invalider(); // jeton révoqué ou clés changées : on en redemandera un
                    }
                    return reponse;
                })
                .build();
    }

    /** Tous les Porteurs enregistrés, retirés compris. */
    public List<FichePorteur> lister() {
        List<FichePorteur> fiches = http.get()
                .uri("/api/parc/porteurs?inclureRetires=true")
                .retrieve()
                .body(LISTE_FICHES);
        return fiches == null ? List.of() : fiches;
    }

    public record AccesMqtt(String utilisateur, String motDePasse) {
        @Override public String toString() { return "AccesMqtt[confidentiel]"; }
    }
    public AccesMqtt identifiantsMqtt(String code) {
        return http.get().uri("/interne/mqtt/porteurs/{code}", code).retrieve().body(AccesMqtt.class);
    }

    public void creer(NouveauPorteur porteur) {
        http.post()
                .uri("/api/parc/porteurs")
                .contentType(MediaType.APPLICATION_JSON)
                .body(porteur)
                .retrieve()
                .toBodilessEntity();
    }
}
