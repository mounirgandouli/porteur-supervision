package tn.tukhnanutha.interventions.securite;

import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Supervision technique : le port de gestion (management.server.port, réseau Docker interne, jamais publié ni routé
 * par la gateway) sert la santé et les métriques Prometheus sans jeton, et rien d'autre. Sur le port applicatif,
 * cette chaîne ne s'applique pas : /actuator/prometheus y reste refusé par la chaîne principale.
 */
@Configuration
public class SecuriteGestion {

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityFilterChain filtreGestion(HttpSecurity http, Environment environnement) throws Exception {
        http
                .securityMatcher(requete -> surPortDeGestion(environnement, requete.getLocalPort()))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(EndpointRequest.to("health", "prometheus")).permitAll()
                        .anyRequest().denyAll());
        return http.build();
    }

    /** Vrai seulement si un port de gestion distinct du port applicatif existe et que la requête arrive dessus. */
    static boolean surPortDeGestion(Environment environnement, int portLocal) {
        String gestion = environnement.getProperty("local.management.port");
        return gestion != null && !gestion.equals(environnement.getProperty("local.server.port"))
                && gestion.equals(String.valueOf(portLocal));
    }
}
