package tn.tukhnanutha.commandes.securite;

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
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

import static tn.tukhnanutha.commandes.securite.RolesKeycloak.ADMIN;
import static tn.tukhnanutha.commandes.securite.RolesKeycloak.DIRECTION;
import static tn.tukhnanutha.commandes.securite.RolesKeycloak.OPERATEUR;
import static tn.tukhnanutha.commandes.securite.RolesKeycloak.RESPONSABLE_FILIALE;
import static tn.tukhnanutha.commandes.securite.RolesKeycloak.TECHNICIEN;

/** Droits sur les commandes (BF6) : ADMIN et OPERATEUR envoient ; tous les rôles métier consultent l'historique. */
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
                        .requestMatchers(HttpMethod.GET, "/ws/commandes", "/ws/commandes/**").hasAnyRole(TOUS)
                        // compte de service Campagnes (BF12) : lecture et envoi ; le type est limité dans le contrôleur
                        .requestMatchers(HttpMethod.GET, "/api/commandes", "/api/commandes/**")
                        .access((auth, ctx) -> new AuthorizationDecision(CompteServiceCampagnes.est(auth.get())
                                || auth.get().getAuthorities().stream().anyMatch(g -> List.of(TOUS).contains(
                                g.getAuthority().replaceFirst("^ROLE_", "")))))
                        .requestMatchers(HttpMethod.POST, "/api/commandes")
                        .access((auth, ctx) -> new AuthorizationDecision(CompteServiceCampagnes.est(auth.get())
                                || auth.get().getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_" + ADMIN)
                                || g.getAuthority().equals("ROLE_" + OPERATEUR))))
                        // documentation OpenAPI (BNF5) : ADMIN seulement, servie par la gateway sous /api/docs/commandes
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
