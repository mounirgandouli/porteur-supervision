package tn.tukhnanutha.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter;

import java.util.List;

/**
 * La gateway refuse toute requête sans jeton Keycloak valide (signature, dates, émetteur, audience).
 * Les droits fins (quel rôle peut faire quoi) sont vérifiés dans chaque service : ils restent protégés
 * même si on les appelait sans passer par ici.
 */
@Configuration
@EnableWebFluxSecurity
public class SecuriteGateway {

    @Bean
    public SecurityWebFilterChain filtreSecurite(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable) // jetons Bearer, pas de cookie de session
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(e -> e
                        .pathMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .pathMatchers("/interne/**", "/api/parc/interne/**").denyAll()
                        .pathMatchers("/api/**", "/ws", "/ws/**").authenticated()
                        .anyExchange().denyAll())
                .oauth2ResourceServer(o -> o
                        .bearerTokenConverter(convertisseurDeJeton())
                        .jwt(jwt -> { }))
                .build();
    }

    /**
     * Le navigateur ne peut pas mettre d'en-tête Authorization sur une connexion WebSocket : pour /ws seulement,
     * le jeton est accepté dans l'URL (?access_token=...). Ailleurs, l'en-tête est obligatoire.
     */
    static ServerAuthenticationConverter convertisseurDeJeton() {
        ServerBearerTokenAuthenticationConverter enTete = new ServerBearerTokenAuthenticationConverter();
        ServerBearerTokenAuthenticationConverter enTeteOuUrl = new ServerBearerTokenAuthenticationConverter();
        enTeteOuUrl.setAllowUriQueryParameter(true);
        return echange -> echange.getRequest().getPath().value().startsWith("/ws")
                ? enTeteOuUrl.convert(echange)
                : enTete.convert(echange);
    }

    @Bean
    public ReactiveJwtDecoder jwtDecoder(SecuriteProperties proprietes) {
        NimbusReactiveJwtDecoder decodeur = NimbusReactiveJwtDecoder.withJwkSetUri(proprietes.jwkSetUri()).build();
        var audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                aud -> aud != null && aud.contains(proprietes.audience()));
        decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(proprietes.issuer()), audience));
        return decodeur;
    }
}
