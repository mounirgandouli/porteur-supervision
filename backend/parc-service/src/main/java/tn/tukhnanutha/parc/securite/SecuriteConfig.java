package tn.tukhnanutha.parc.securite;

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

import static tn.tukhnanutha.parc.securite.RolesKeycloak.ADMIN;
import static tn.tukhnanutha.parc.securite.RolesKeycloak.OPERATEUR;
import static tn.tukhnanutha.parc.securite.RolesKeycloak.RESPONSABLE_FILIALE;
import static tn.tukhnanutha.parc.securite.RolesKeycloak.SIMULATEUR;

/**
 * Droits sur la gestion du parc (BF1). Vérifiés ici même si la gateway a déjà validé le jeton :
 * un service joignable sur le réseau interne ne doit pas faire confiance à son appelant.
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
                        .requestMatchers(HttpMethod.GET, "/interne/mqtt/porteurs/*").access((auth, contexte) -> {
                            var authentification = auth.get();
                            boolean autorise = authentification instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken j
                                && j.getAuthorities().stream().anyMatch(r -> r.getAuthority().equals("ROLE_IDENTIFIANTS_MQTT"))
                                && "simulateur".equals(j.getToken().getClaimAsString("azp"))
                                && "service-account-simulateur".equals(j.getToken().getClaimAsString("preferred_username"));
                            return new org.springframework.security.authorization.AuthorizationDecision(autorise);
                        })
                        .requestMatchers(HttpMethod.GET, "/api/parc/**")
                        .hasAnyRole(ADMIN, OPERATEUR, RESPONSABLE_FILIALE, SIMULATEUR)
                        // le simulateur crée le jeu de données initial quand le parc est vide
                        .requestMatchers(HttpMethod.POST, "/api/parc/porteurs").hasAnyRole(ADMIN, SIMULATEUR)
                        .requestMatchers("/api/parc/**").hasRole(ADMIN)
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/parc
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
