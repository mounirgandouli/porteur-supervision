package tn.tukhnanutha.parc.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Droits par rôle sur la gestion du parc : qui peut lire, qui peut modifier. */
@SpringBootTest
@AutoConfigureMockMvc
class SecuriteParcTest {

    @Autowired MockMvc mvc;

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    /** Un code différent à chaque ajout (System.nanoTime() % 1000 n'offrait que 10 valeurs sous Windows : collisions). */
    private static final AtomicInteger NUMERO = new AtomicInteger(100);

    private static MockHttpServletRequestBuilder ajout() {
        return post("/api/parc/porteurs").contentType(MediaType.APPLICATION_JSON).content("""
                {"code": "TN-SEC-%d", "type": "B", "ville": "Sousse", "latitude": 35.8, "longitude": 10.6,
                 "dateMiseEnServicePrevue": "2026-11-15"}""".formatted(NUMERO.incrementAndGet()));
    }

    @Test
    void sansJetonToutEstRefuse() throws Exception {
        mvc.perform(get("/api/parc/porteurs")).andExpect(status().isUnauthorized());
        mvc.perform(ajout()).andExpect(status().isUnauthorized());
    }

    @Test
    void laSanteDuServiceResteAccessibleSansJeton() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void lectureDuParcAutoriseeAuxRolesConcernes() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR", "RESPONSABLE_FILIALE", "SIMULATEUR"}) {
            mvc.perform(get("/api/parc/porteurs").with(role(r))).andExpect(status().isOk());
        }
        for (String r : new String[]{"TECHNICIEN", "DIRECTION"}) {
            mvc.perform(get("/api/parc/porteurs").with(role(r))).andExpect(status().isForbidden());
        }
    }

    @Test
    void seulLAdminModifieLeParc() throws Exception {
        for (String r : new String[]{"OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"}) {
            mvc.perform(ajout().with(role(r))).andExpect(status().isForbidden());
            mvc.perform(put("/api/parc/porteurs/TN-X").with(role(r)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"A\",\"dateMiseEnServicePrevue\":\"2026-12-01\"}")).andExpect(status().isForbidden());
            mvc.perform(post("/api/parc/porteurs/TN-X/retrait").with(role(r)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"motif\":\"test\"}")).andExpect(status().isForbidden());
            mvc.perform(delete("/api/parc/porteurs/TN-X").with(role(r))).andExpect(status().isForbidden());
        }
        mvc.perform(ajout().with(role("ADMIN"))).andExpect(status().isCreated());
    }

    @Test
    void leSimulateurPeutCreerLeJeuInitialMaisRienDautre() throws Exception {
        mvc.perform(ajout().with(role("SIMULATEUR"))).andExpect(status().isCreated());
        mvc.perform(delete("/api/parc/porteurs/TN-X").with(role("SIMULATEUR"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/parc/porteurs/TN-X/maintenance").with(role("SIMULATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"x\"}")).andExpect(status().isForbidden());
    }

    @Test
    void unJetonSansRoleConnuEstRefuse() throws Exception {
        mvc.perform(get("/api/parc/porteurs").with(jwt())).andExpect(status().isForbidden());
    }
}
