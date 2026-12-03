package tn.tukhnanutha.telemetrie;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import tn.tukhnanutha.telemetrie.domaine.EvaluateurStatut;

import java.time.Clock;

@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class TelemetryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(TelemetryServiceApplication.class, args);
    }

    /** Horloge injectée : permet de simuler le temps qui passe dans les tests. */
    @Bean
    public Clock horloge() {
        return Clock.systemUTC();
    }

    @Bean
    public EvaluateurStatut evaluateurStatut() {
        return new EvaluateurStatut();
    }
}
