package tn.tukhnanutha.utilisateurs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import tn.tukhnanutha.utilisateurs.domaine.GenerateurMotDePasse;

import java.security.SecureRandom;
import java.time.Duration;

@SpringBootApplication
@ConfigurationPropertiesScan
public class UserServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserServiceApplication.class, args);
    }

    @Bean
    public GenerateurMotDePasse generateurMotDePasse() {
        return new GenerateurMotDePasse(new SecureRandom());
    }

    /** Délais courts vers Keycloak : un administrateur ne doit pas attendre une minute une erreur. */
    @Bean
    public RestClientCustomizer delaisClientHttp() {
        var reglages = ClientHttpRequestFactorySettings.DEFAULTS
                .withConnectTimeout(Duration.ofSeconds(3))
                .withReadTimeout(Duration.ofSeconds(10));
        return builder -> builder.requestFactory(ClientHttpRequestFactories.get(reglages));
    }
}
