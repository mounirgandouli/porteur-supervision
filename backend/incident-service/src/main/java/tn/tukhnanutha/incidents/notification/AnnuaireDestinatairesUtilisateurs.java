package tn.tukhnanutha.incidents.notification;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.incidents.IncidentsProperties;

import java.util.List;

/** Lit les destinataires sur le point interne du service Utilisateurs, avec le jeton du compte de service. */
@Component
public class AnnuaireDestinatairesUtilisateurs implements AnnuaireDestinataires {

    private final RestClient http;
    private final IncidentsProperties proprietes;
    private final JetonService jetons;

    public AnnuaireDestinatairesUtilisateurs(RestClient.Builder builder, IncidentsProperties proprietes, JetonService jetons) {
        this.http = builder.build();
        this.proprietes = proprietes;
        this.jetons = jetons;
    }

    @Override
    public List<Destinataire> destinataires(String role, String filiale) {
        try {
            return appeler(role, filiale);
        } catch (HttpClientErrorException.Unauthorized e) {
            jetons.invalider(); // jeton expiré ou révoqué : un seul nouvel essai
            return appeler(role, filiale);
        }
    }

    private List<Destinataire> appeler(String role, String filiale) {
        List<Destinataire> reponse = http.get()
                .uri(proprietes.utilisateursUrl() + "/interne/destinataires?role={role}" + (filiale == null ? "" : "&filiale={filiale}"),
                        filiale == null ? new Object[]{role} : new Object[]{role, filiale})
                .headers(h -> h.setBearerAuth(jetons.jeton()))
                .retrieve()
                .body(new ParameterizedTypeReference<List<Destinataire>>() {
                });
        return reponse == null ? List.of() : reponse;
    }
}
