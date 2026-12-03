package tn.tukhnanutha.telemetrie.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.oneOf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Droits par rôle sur la supervision et les pannes de démonstration. */
@SpringBootTest
@AutoConfigureMockMvc
class SecuriteTelemetrieTest {

    private static final String[] TOUS = {"ADMIN", "OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"};

    @Autowired MockMvc mvc;

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static MockHttpServletRequestBuilder panne() {
        return post("/api/demo/pannes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"porteurCode\":\"TN-INCONNU\",\"panne\":\"BATTERIE\"}");
    }

    @Test
    void sansJetonToutEstRefuse() throws Exception {
        mvc.perform(get("/api/porteurs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/statistiques")).andExpect(status().isUnauthorized());
        mvc.perform(panne()).andExpect(status().isUnauthorized());
    }

    @Test
    void laSanteDuServiceResteAccessibleSansJeton() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void tousLesProfilsLisentLaSupervision() throws Exception {
        for (String r : TOUS) {
            mvc.perform(get("/api/porteurs").with(role(r))).andExpect(status().isOk());
            mvc.perform(get("/api/statistiques").with(role(r))).andExpect(status().isOk());
            mvc.perform(get("/api/porteurs/TN-INCONNU/mesures").with(role(r))).andExpect(status().isNotFound());
        }
    }

    @Test
    void leCompteDeServiceCampagnesLitSeulementLEtatDUnPorteur() throws Exception {
        var compte = jwt().jwt(j -> j.claim("azp", "campagne-service").claim("preferred_username",
                "service-account-campagne-service")).authorities(new SimpleGrantedAuthority("ROLE_DIFFUSION_CAMPAGNES"));
        mvc.perform(get("/api/porteurs/TN-INCONNU").with(compte)).andExpect(status().isNotFound()); // sécurité franchie
        mvc.perform(get("/api/porteurs").with(compte)).andExpect(status().isForbidden());
        mvc.perform(get("/api/statistiques").with(compte)).andExpect(status().isForbidden());
        mvc.perform(get("/api/porteurs/TN-INCONNU/mesures").with(compte)).andExpect(status().isForbidden());
        mvc.perform(panne().with(compte)).andExpect(status().isForbidden());
        var autreClient = jwt().jwt(j -> j.claim("azp", "simulateur").claim("preferred_username",
                "service-account-campagne-service")).authorities(new SimpleGrantedAuthority("ROLE_DIFFUSION_CAMPAGNES"));
        mvc.perform(get("/api/porteurs/TN-INCONNU").with(autreClient)).andExpect(status().isForbidden());
    }

    @Test
    void seulsAdminEtOperateurForcentDesPannes() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR"}) {
            // autorisé : la demande passe la sécurité et échoue ensuite sur le Porteur inconnu
            mvc.perform(panne().with(role(r))).andExpect(status().isNotFound());
        }
        for (String r : new String[]{"RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION", "SIMULATEUR"}) {
            mvc.perform(panne().with(role(r))).andExpect(status().isForbidden());
        }
    }

    @Test
    void laConfigurationDeLaDemoEstReserveeAAdminEtOperateur() throws Exception {
        mvc.perform(get("/api/demo/configuration")).andExpect(status().isUnauthorized());
        for (String r : new String[]{"ADMIN", "OPERATEUR"}) {
            mvc.perform(get("/api/demo/configuration").with(role(r))).andExpect(status().isOk());
        }
        for (String r : new String[]{"RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION", "SIMULATEUR"}) {
            mvc.perform(get("/api/demo/configuration").with(role(r))).andExpect(status().isForbidden());
        }
    }

    @Test
    void leCompteDuSimulateurNeLitPasLaSupervision() throws Exception {
        mvc.perform(get("/api/porteurs").with(role("SIMULATEUR"))).andExpect(status().isForbidden());
    }

    @Test
    void lesAutresMethodesSontRefusees() throws Exception {
        mvc.perform(post("/api/porteurs").with(role("ADMIN"))).andExpect(status().is(not(oneOf(200, 201, 202, 204))));
    }
}
