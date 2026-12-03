package tn.tukhnanutha.telemetrie.securite;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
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

import static tn.tukhnanutha.telemetrie.securite.RolesKeycloak.ADMIN;
import static tn.tukhnanutha.telemetrie.securite.RolesKeycloak.DIRECTION;
import static tn.tukhnanutha.telemetrie.securite.RolesKeycloak.OPERATEUR;
import static tn.tukhnanutha.telemetrie.securite.RolesKeycloak.RESPONSABLE_FILIALE;
import static tn.tukhnanutha.telemetrie.securite.RolesKeycloak.TECHNICIEN;

/**
 * Droits sur la supervision (BF1) : tous les profils la consultent ; seuls ADMIN et OPERATEUR
 * peuvent forcer des pannes de démonstration.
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
                        // état d'un Porteur lu par le compte de service Campagnes (via commande-service, BF12)
                        .requestMatchers(HttpMethod.GET, "/api/porteurs/*")
                        .access((auth, ctx) -> new AuthorizationDecision(CompteServiceCampagnes.est(auth.get())
                                || auth.get().getAuthorities().stream().anyMatch(g -> List.of(ADMIN, OPERATEUR,
                                RESPONSABLE_FILIALE, TECHNICIEN, DIRECTION).contains(
                                g.getAuthority().replaceFirst("^ROLE_", "")))))
                        .requestMatchers(HttpMethod.GET, "/api/porteurs/**", "/api/statistiques")
                        .hasAnyRole(ADMIN, OPERATEUR, RESPONSABLE_FILIALE, TECHNICIEN, DIRECTION)
                        .requestMatchers(HttpMethod.POST, "/api/demo/**").hasAnyRole(ADMIN, OPERATEUR)
                        .requestMatchers(HttpMethod.GET, "/api/demo/configuration").hasAnyRole(ADMIN, OPERATEUR)
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/telemetrie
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
