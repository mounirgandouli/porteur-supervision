package tn.tukhnanutha.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;

import java.time.Duration;

/** Point d'entrée unique de l'API (BF1) : le frontend n'appelle plus que la gateway. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class GatewayApplication {

    /** Durée maximale pendant laquelle l'adresse IP d'un service reste en cache. */
    static final Duration CACHE_DNS = Duration.ofSeconds(5);

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }

    /**
     * Le résolveur DNS de reactor-netty garde les adresses en cache : quand un seul service est recréé
     * (docker compose up d'un service), il reçoit une nouvelle IP et la gateway répondrait 500 (connexion refusée
     * sur l'ancienne adresse). Un cache court suit les redémarrages en quelques secondes.
     */
    @Bean
    public HttpClientCustomizer cacheDnsCourt() {
        return client -> client.resolver(r -> r.cacheMaxTimeToLive(CACHE_DNS).cacheNegativeTimeToLive(Duration.ZERO));
    }
}
