package tn.tukhnanutha.utilisateurs.securite;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

/** Gestion des utilisateurs : ADMIN seulement, pour toute l'API ; /interne/destinataires : compte de service Incidents. */
@Configuration
public class SecuriteConfig {

    @Bean
    public SecurityFilterChain filtreSecurite(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable) // API sans session ni cookie : jeton Bearer seulement
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        // service Incidents (BF11) uniquement : rôle technique + client + compte de service exacts
                        .requestMatchers(HttpMethod.GET, "/interne/destinataires").access((auth, contexte) -> {
                            var authentification = auth.get();
                            boolean autorise = authentification instanceof JwtAuthenticationToken j
                                    && j.getAuthorities().stream().anyMatch(r -> r.getAuthority().equals("ROLE_DESTINATAIRES_NOTIFICATION"))
                                    && "incident-service".equals(j.getToken().getClaimAsString("azp"))
                                    && "service-account-incident-service".equals(j.getToken().getClaimAsString("preferred_username"));
                            return new AuthorizationDecision(autorise);
                        })
                        .requestMatchers(HttpMethod.GET, "/api/utilisateurs/techniciens")
                        .hasAnyRole(RolesKeycloak.ADMIN, RolesKeycloak.OPERATEUR)
                        .requestMatchers("/api/utilisateurs", "/api/utilisateurs/**").hasRole(RolesKeycloak.ADMIN)
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/utilisateurs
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
