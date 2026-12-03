package tn.tukhnanutha.commandes.web;

import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Tests métier : chaque requête MockMvc porte un jeton ADMIN (les droits sont testés dans SecuriteCommandesTest). */
@TestConfiguration
class ConfigJetonAdmin {

    @Bean
    MockMvcBuilderCustomizer jetonAdminParDefaut() {
        return b -> b.defaultRequest(get("/").with(jwt()
                .jwt(j -> j.tokenValue("jeton-admin").claim("preferred_username", "admin"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }
}
