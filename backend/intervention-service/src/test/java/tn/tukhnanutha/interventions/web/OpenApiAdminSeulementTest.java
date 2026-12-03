package tn.tukhnanutha.interventions.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** BNF5 : la description OpenAPI du service est servie à l'ADMIN seulement (la gateway l'expose sous /api/docs). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestInterventions.class)
class OpenApiAdminSeulementTest {

    @Autowired MockMvc mvc;

    @Test
    void laDescriptionOpenApiEstReserveeAuRoleAdmin() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        for (String role : new String[]{"OPERATEUR", "DIRECTION", "TECHNICIEN", "RESPONSABLE_FILIALE"}) {
            mvc.perform(get("/v3/api-docs").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/v3/api-docs").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.info.title").value("Service Interventions"))
                .andExpect(jsonPath("$.paths").isNotEmpty());
    }
}
