package tn.tukhnanutha.parc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

@org.springframework.scheduling.annotation.EnableScheduling
@SpringBootApplication
@ConfigurationPropertiesScan
public class ParcServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ParcServiceApplication.class, args);
    }

    /** Horloge injectée : permet de maîtriser le temps dans les tests. */
    @Bean
    public Clock horloge() {
        return Clock.systemUTC();
    }
}
