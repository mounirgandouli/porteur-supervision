package tn.tukhnanutha.alertes.securite;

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
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

import static tn.tukhnanutha.alertes.securite.RolesKeycloak.ADMIN;
import static tn.tukhnanutha.alertes.securite.RolesKeycloak.DIRECTION;
import static tn.tukhnanutha.alertes.securite.RolesKeycloak.OPERATEUR;
import static tn.tukhnanutha.alertes.securite.RolesKeycloak.RESPONSABLE_FILIALE;

/**
 * Droits sur les alertes et les règles (BF1). Les responsables de filiale ne voient qu'une partie
 * des alertes : ce filtrage-là est fait par VisibiliteAlertes (API et WebSocket).
 */
@Configuration
public class SecuriteConfig {

    /** Le TECHNICIEN ne voit pas les alertes (cahier des charges) : il travaille sur ses interventions. */
    private static final String[] LECTEURS = {ADMIN, OPERATEUR, RESPONSABLE_FILIALE, DIRECTION};

    @Bean
    public SecurityFilterChain filtreSecurite(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // API sans session ni cookie : jeton Bearer seulement
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.GET, "/ws", "/ws/**").hasAnyRole(LECTEURS)
                        .requestMatchers(HttpMethod.GET, "/api/alertes", "/api/alertes/**").hasAnyRole(LECTEURS)
                        .requestMatchers(HttpMethod.POST, "/api/alertes/*/acquitter", "/api/alertes/*/resoudre",
                                "/api/alertes/*/cloturer").hasAnyRole(ADMIN, OPERATEUR)
                        .requestMatchers(HttpMethod.GET, "/api/regles", "/api/regles/**")
                        .hasAnyRole(ADMIN, OPERATEUR, RESPONSABLE_FILIALE)
                        .requestMatchers("/api/regles", "/api/regles/**").hasRole(ADMIN)
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/alertes
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o
                        .bearerTokenResolver(resolveurDeJeton())
                        .jwt(j -> j.jwtAuthenticationConverter(RolesKeycloak.convertisseur())));
        return http.build();
    }

    /**
     * Un navigateur ne peut pas ajouter d'en-tête Authorization à une connexion WebSocket : pour /ws seulement,
     * le jeton est accepté dans l'URL (?access_token=...). Partout ailleurs, en-tête obligatoire.
     */
    static BearerTokenResolver resolveurDeJeton() {
        DefaultBearerTokenResolver enTete = new DefaultBearerTokenResolver();
        DefaultBearerTokenResolver enTeteOuUrl = new DefaultBearerTokenResolver();
        enTeteOuUrl.setAllowUriQueryParameter(true);
        return requete -> requete.getRequestURI().startsWith("/ws")
                ? enTeteOuUrl.resolve(requete)
                : enTete.resolve(requete);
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
