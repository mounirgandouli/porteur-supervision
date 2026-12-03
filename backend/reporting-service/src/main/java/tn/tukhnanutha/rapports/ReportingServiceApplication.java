package tn.tukhnanutha.rapports;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ReportingServiceApplication {

    public static void main(String[] args) {
        // graphiques JFreeChart dessinés sans écran (conteneur)
        System.setProperty("java.awt.headless", "true");
        SpringApplication.run(ReportingServiceApplication.class, args);
    }

    /** Horloge injectée : permet de maîtriser le temps (périodes, « aujourd'hui ») dans les tests. */
    @Bean
    public Clock horloge() {
        return Clock.systemUTC();
    }
}
