package tn.tukhnanutha.alertes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import tn.tukhnanutha.alertes.domaine.MoteurRegles;
import tn.tukhnanutha.alertes.domaine.ReglePreventive;

import java.time.Clock;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class AlertServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AlertServiceApplication.class, args);
    }

    /** Horloge injectée : permet de maîtriser le temps dans les tests. */
    @Bean
    public Clock horloge() {
        return Clock.systemUTC();
    }

    /** Seuils de l'alerte préventive : deux variables d'environnement partagées avec ia-service (.env). */
    @Bean
    public ReglePreventive reglePreventive(
            @Value("${ia.seuil-autonomie-h:${IA_SEUIL_AUTONOMIE_H:3}}") double seuilAutonomieH,
            @Value("${ia.seuil-risque:${IA_SEUIL_RISQUE:70}}") int seuilRisque) {
        return new ReglePreventive(seuilAutonomieH, seuilRisque);
    }

    @Bean
    public MoteurRegles moteurRegles() {
        return new MoteurRegles();
    }
}
