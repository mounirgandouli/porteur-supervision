package tn.tukhnanutha.incidents.notification;

import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class ConfigHttp {

    /** Appels à Keycloak et au service Utilisateurs : le premier appel du service Utilisateurs (jeton admin Keycloak, liste des comptes) peut dépasser 5 s à froid ; la passe d envoi est reprise en cas d échec. */
    @Bean
    public RestClientCustomizer delaisRestClient() {
        var reglages = ClientHttpRequestFactorySettings.DEFAULTS
                .withConnectTimeout(Duration.ofSeconds(3))
                .withReadTimeout(Duration.ofSeconds(15));
        return b -> b.requestFactory(ClientHttpRequestFactories.get(reglages));
    }
}
