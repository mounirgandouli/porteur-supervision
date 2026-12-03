package tn.tukhnanutha.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;

import java.net.InetSocketAddress;

/**
 * Supervision technique : le port de gestion (management.server.port, réseau Docker interne, jamais publié) sert la
 * santé et les métriques Prometheus sans jeton, et rien d'autre. Sur le port applicatif cette chaîne ne s'applique pas.
 */
@Configuration
public class SecuriteGestion {

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityWebFilterChain filtreGestion(ServerHttpSecurity http, Environment environnement) {
        ServerWebExchangeMatcher surPortGestion = echange -> {
            InetSocketAddress locale = echange.getRequest().getLocalAddress();
            String gestion = environnement.getProperty("local.management.port");
            boolean oui = locale != null && gestion != null && !gestion.equals(environnement.getProperty("local.server.port"))
                    && gestion.equals(String.valueOf(locale.getPort()));
            return oui ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        };
        return http
                .securityMatcher(surPortGestion)
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(e -> e
                        .pathMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                        .anyExchange().denyAll())
                .build();
    }
}
