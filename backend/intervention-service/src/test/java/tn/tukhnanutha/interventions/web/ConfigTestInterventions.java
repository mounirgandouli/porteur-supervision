package tn.tukhnanutha.interventions.web;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;

import java.time.Instant;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/** Configuration commune aux tests d'API : même contexte Spring réutilisé entre les classes. */
@TestConfiguration
class ConfigTestInterventions {

    static final Instant DEPART = Instant.parse("2026-10-30T10:00:00Z");

    @Bean
    @Primary
    HorlogeReglable horlogeTest() {
        return new HorlogeReglable(DEPART);
    }

    @Bean
    @Primary
    Faux.Refs referentielsTest() {
        return new Faux.Refs();
    }

    @Bean
    @Primary
    Faux.Publicateur publicateurTest() {
        return new Faux.Publicateur();
    }

    /** Jeton d'un utilisateur : le « sub » sert ici d'identifiant (nom de l'authentification). */
    static JwtRequestPostProcessor jeton(String login, String role) {
        return jeton(login, role, null);
    }

    static JwtRequestPostProcessor jeton(String login, String role, String filiale) {
        return jwt().jwt(j -> {
                    j.subject(login).tokenValue("jeton-" + login).claim("preferred_username", login);
                    if (filiale != null) {
                        j.claim("filiale", filiale);
                    }
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
