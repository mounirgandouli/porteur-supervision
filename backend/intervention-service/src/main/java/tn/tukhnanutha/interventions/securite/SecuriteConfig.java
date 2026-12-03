package tn.tukhnanutha.interventions.securite;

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

import static tn.tukhnanutha.interventions.securite.RolesKeycloak.ADMIN;
import static tn.tukhnanutha.interventions.securite.RolesKeycloak.DIRECTION;
import static tn.tukhnanutha.interventions.securite.RolesKeycloak.OPERATEUR;
import static tn.tukhnanutha.interventions.securite.RolesKeycloak.RESPONSABLE_FILIALE;
import static tn.tukhnanutha.interventions.securite.RolesKeycloak.TECHNICIEN;

/**
 * Droits sur les interventions (BF7) : ADMIN et OPERATEUR créent, assignent et annulent ; le TECHNICIEN démarre et
 * termine les siennes ; tous consultent, dans leur périmètre (VisibiliteInterventions).
 */
@Configuration
public class SecuriteConfig {

    private static final String[] TOUS = {ADMIN, OPERATEUR, RESPONSABLE_FILIALE, TECHNICIEN, DIRECTION};

    @Bean
    public SecurityFilterChain filtreSecurite(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // API sans session ni cookie : jeton Bearer seulement
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        // stock des pièces (avant la règle générale : RESPONSABLE_FILIALE n'y a pas accès)
                        .requestMatchers(HttpMethod.GET, "/api/interventions/stock", "/api/interventions/stock/**",
                                "/api/stock", "/api/stock/**").hasAnyRole(ADMIN, OPERATEUR, DIRECTION, TECHNICIEN)
                        .requestMatchers(HttpMethod.PUT, "/api/interventions/stock/*", "/api/stock/*").hasAnyRole(ADMIN, OPERATEUR)
                        .requestMatchers("/api/interventions/stock", "/api/interventions/stock/**", "/api/stock", "/api/stock/**")
                        .denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/interventions", "/api/interventions/**").hasAnyRole(TOUS)
                        .requestMatchers(HttpMethod.POST, "/api/interventions/equipements").hasAnyRole(ADMIN, OPERATEUR)
                        .requestMatchers(HttpMethod.POST, "/api/interventions").hasAnyRole(ADMIN, OPERATEUR)
                        .requestMatchers(HttpMethod.PUT, "/api/interventions/*/technicien").hasAnyRole(ADMIN, OPERATEUR)
                        .requestMatchers(HttpMethod.POST, "/api/interventions/*/annuler").hasAnyRole(ADMIN, OPERATEUR)
                        .requestMatchers(HttpMethod.POST, "/api/interventions/*/demarrer", "/api/interventions/*/terminer")
                        .hasRole(TECHNICIEN)
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/interventions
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
