package tn.tukhnanutha.campagnes.securite;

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

/**
 * Droits BF12 : gestion = ADMIN + responsable TPUB ; lecture = gestion + OPERATEUR + DIRECTION. Tout le reste
 * (autres responsables, technicien, routes inconnues) est refusé.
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
                        // l'aperçu des écrans d'un ciblage sert à écrire une campagne : réservé aux gestionnaires
                        .requestMatchers(HttpMethod.GET, "/api/campagnes/ecrans")
                        .access((auth, ctx) -> new AuthorizationDecision(DroitsCampagnes.gestionnaire(auth.get())))
                        .requestMatchers(HttpMethod.GET, "/api/annonceurs", "/api/annonceurs/**", "/api/campagnes",
                                "/api/campagnes/**")
                        .access((auth, ctx) -> new AuthorizationDecision(DroitsCampagnes.lecteur(auth.get())))
                        .requestMatchers(HttpMethod.POST, "/api/annonceurs", "/api/campagnes", "/api/campagnes/*/visuel",
                                "/api/campagnes/*/verification", "/api/campagnes/*/validation",
                                "/api/campagnes/*/suspension", "/api/campagnes/*/reprise", "/api/campagnes/*/brouillon")
                        .access((auth, ctx) -> new AuthorizationDecision(DroitsCampagnes.gestionnaire(auth.get())))
                        .requestMatchers(HttpMethod.PUT, "/api/annonceurs/*", "/api/campagnes/*")
                        .access((auth, ctx) -> new AuthorizationDecision(DroitsCampagnes.gestionnaire(auth.get())))
                        .requestMatchers(HttpMethod.PATCH, "/api/campagnes/*/fin")
                        .access((auth, ctx) -> new AuthorizationDecision(DroitsCampagnes.gestionnaire(auth.get())))
                        .requestMatchers(HttpMethod.DELETE, "/api/campagnes/*")
                        .access((auth, ctx) -> new AuthorizationDecision(DroitsCampagnes.gestionnaire(auth.get())))
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/campagnes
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
