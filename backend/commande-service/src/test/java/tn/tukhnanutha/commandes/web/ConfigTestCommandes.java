package tn.tukhnanutha.commandes.web;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Instant;

/** Configuration commune aux tests d'API : même contexte Spring réutilisé entre les classes. */
@TestConfiguration
class ConfigTestCommandes {

    static final Instant DEPART = Instant.parse("2026-10-30T10:00:00Z");

    @Bean
    @Primary
    HorlogeReglable horlogeTest() {
        return new HorlogeReglable(DEPART);
    }

    @Bean
    @Primary
    Faux.Envoi envoiTest() {
        return new Faux.Envoi();
    }

    @Bean
    @Primary
    Faux.Etats etatsTest() {
        return new Faux.Etats();
    }

    @Bean
    @Primary
    Faux.Publicateur publicateurTest() {
        return new Faux.Publicateur();
    }
}
