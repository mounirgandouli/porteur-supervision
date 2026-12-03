package tn.tukhnanutha.rapports.securite;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

import static tn.tukhnanutha.rapports.securite.RolesKeycloak.ADMIN;
import static tn.tukhnanutha.rapports.securite.RolesKeycloak.DIRECTION;
import static tn.tukhnanutha.rapports.securite.RolesKeycloak.RESPONSABLE_FILIALE;

/**
 * Droits sur les rapports (BF10) : ADMIN et DIRECTION voient tout, un RESPONSABLE_FILIALE les sections de sa filiale
 * (VisibiliteRapports) ; OPERATEUR et TECHNICIEN n'ont pas accès. Lecture seule.
 */
@Configuration
public class SecuriteConfig {

    @Bean
    public SecurityFilterChain filtreSecurite(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // API sans session ni cookie : jeton Bearer seulement
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        // page d'erreur de Spring Boot : une erreur serveur reste une 500 (et non une 403 trompeuse)
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/rapports/**").hasAnyRole(ADMIN, DIRECTION, RESPONSABLE_FILIALE)
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/rapports
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(RolesKeycloak.convertisseur())));
        return http.build();
    }

    /** Signature (clés du realm), dates, émetteur et audience « supervision-api ». */
    @Bean
    public JwtDecoder jwtDecoder(SecuriteProperties proprietes) {
        NimbusJwtDecoder decodeur = NimbusJwtDecoder.withJwkSetUri(proprietes.jwkSetUri()).build();
        var audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                aud -> aud != null && aud.contains(proprietes.audience()));
        decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(proprietes.issuer()), audience));
        return decodeur;
    }
}
