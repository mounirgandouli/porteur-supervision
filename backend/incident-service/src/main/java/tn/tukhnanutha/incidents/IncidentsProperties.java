package tn.tukhnanutha.incidents;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;
import java.util.List;

/**
 * @param delaiCloture   délai après la résolution au bout duquel un incident est clôturé si la panne n'est pas revenue
 * @param utilisateursUrl service Utilisateurs (adresses e-mail des destinataires d'une escalade, point /interne)
 * @param keycloak       compte de service du service Incidents (client_credentials)
 * @param courriel       envoi des e-mails d'escalade
 * @param urlInterface   adresse publique de l'interface, pour les liens des e-mails
 * @param fuseau         fuseau d'affichage des dates dans les e-mails
 */
@ConfigurationProperties(prefix = "incidents")
public record IncidentsProperties(
        Kafka kafka,
        Duration delaiCloture,
        List<String> originesAutorisees,
        String utilisateursUrl,
        Keycloak keycloak,
        Courriel courriel,
        String urlInterface,
        ZoneId fuseau
) {
    public IncidentsProperties {
        if (delaiCloture == null) {
            delaiCloture = Duration.ofHours(24);
        }
        if (courriel == null) {
            courriel = new Courriel(true, "supervision@tukhnanutha.tn", 3);
        }
        if (urlInterface == null || urlInterface.isBlank()) {
            urlInterface = "http://localhost:4200";
        }
        if (fuseau == null) {
            fuseau = ZoneId.of("Africa/Tunis");
        }
    }

    public record Kafka(boolean enabled, String topicAlertes, String topicInterventions, String topicIncidents,
                        String topicCampagnes) {
    }

    /** Le secret n'apparaît jamais dans toString (journaux, traces). */
    public record Keycloak(String tokenUri, String clientId, String clientSecret) {
        @Override
        public String toString() {
            return "Keycloak[tokenUri=" + tokenUri + ", clientId=" + clientId + ", clientSecret=***]";
        }
    }

    /** @param tentativesMax nombre d'essais d'envoi d'un e-mail d'escalade avant de l'abandonner (ECHEC) */
    public record Courriel(boolean actif, String expediteur, int tentativesMax) {
        public Courriel {
            if (tentativesMax <= 0) {
                tentativesMax = 3;
            }
            if (expediteur == null || expediteur.isBlank()) {
                expediteur = "supervision@tukhnanutha.tn";
            }
        }
    }
}
