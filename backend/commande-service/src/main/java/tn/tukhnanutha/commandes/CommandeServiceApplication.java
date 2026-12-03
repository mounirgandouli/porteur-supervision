package tn.tukhnanutha.commandes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.Duration;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class CommandeServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CommandeServiceApplication.class, args);
    }

    /** Horloge injectée : permet de maîtriser le temps dans les tests (expiration des commandes). */
    @Bean
    public Clock horloge() {
        return Clock.systemUTC();
    }

    /** Appels au service Télémétrie : délais courts, l'utilisateur attend la réponse. */
    @Bean
    public RestClientCustomizer delaisRestClient() {
        var reglages = ClientHttpRequestFactorySettings.DEFAULTS
                .withConnectTimeout(Duration.ofSeconds(3))
                .withReadTimeout(Duration.ofSeconds(5));
        return b -> b.requestFactory(ClientHttpRequestFactories.get(reglages));
    }
}
