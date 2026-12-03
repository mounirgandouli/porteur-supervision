package tn.tukhnanutha.alertes.web;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Instant;

/** Configuration commune aux tests d'API : même contexte Spring réutilisé entre les classes. */
@TestConfiguration
class ConfigTestAlertes {

    static final Instant DEPART = Instant.parse("2026-10-29T12:00:00Z");

    @Bean
    @Primary
    HorlogeReglable horlogeTest() {
        return new HorlogeReglable(DEPART);
    }

    @Bean
    @Primary
    PublicateurAlertesMemoire publicateurTest() {
        return new PublicateurAlertesMemoire();
    }
}
