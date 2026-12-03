package tn.tukhnanutha.campagnes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class CampagneServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampagneServiceApplication.class, args);
    }

    /** Horloge injectée : toute règle de date ou de délai l'utilise, jamais Instant.now(). */
    @Bean
    public Clock horloge() {
        return Clock.systemUTC();
    }
}
