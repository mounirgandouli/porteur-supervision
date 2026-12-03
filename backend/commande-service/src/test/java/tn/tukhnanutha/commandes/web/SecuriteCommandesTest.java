package tn.tukhnanutha.commandes.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.commandes.depot.CommandeRepository;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Droits par rôle : ADMIN et OPERATEUR envoient, tous les rôles métier consultent l'historique. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestCommandes.class)
class SecuriteCommandesTest {

    private static final String[] TOUS = {"ADMIN", "OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"};
    private static final String CORPS = "{\"porteurCode\":\"TN-SOU-001\",\"type\":\"MODE_ECONOMIE\",\"parametres\":{\"actif\":true}}";

    @Autowired MockMvc mvc;
    @Autowired CommandeRepository depot;
    @Autowired Faux.Etats etats;
    @Autowired Faux.Envoi envoi;

    @BeforeEach
    void preparer() {
        depot.deleteAll();
        envoi.vider();
        etats.vider();
        etats.poser("TN-SOU-001", "A", "EN_SERVICE", "EN_SERVICE");
    }

    private static JwtRequestPostProcessor role(String role) {
        return jwt().jwt(j -> j.claim("preferred_username", role.toLowerCase()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void sansJeton401() throws Exception {
        mvc.perform(get("/api/commandes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/commandes").contentType(MediaType.APPLICATION_JSON).content(CORPS))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/ws/commandes")).andExpect(status().isUnauthorized());
    }

    @Test
    void seulsAdminEtOperateurEnvoient() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR"}) {
            mvc.perform(post("/api/commandes").with(role(r)).contentType(MediaType.APPLICATION_JSON).content(CORPS))
                    .andExpect(status().isCreated());
        }
        for (String r : new String[]{"RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION", "SIMULATEUR"}) {
            mvc.perform(post("/api/commandes").with(role(r)).contentType(MediaType.APPLICATION_JSON).content(CORPS))
                    .andExpect(status().isForbidden());
        }
        org.junit.jupiter.api.Assertions.assertEquals(2, envoi.envoyees.size());
    }

    @Test
    void tousLesRolesMetierConsultentLHistorique() throws Exception {
        for (String r : TOUS) {
            mvc.perform(get("/api/commandes").with(role(r))).andExpect(status().isOk());
            mvc.perform(get("/api/commandes").param("porteur", "TN-SOU-001").with(role(r))).andExpect(status().isOk());
        }
        mvc.perform(get("/api/commandes").with(role("SIMULATEUR"))).andExpect(status().isForbidden());
    }

    private static JwtRequestPostProcessor compteCampagnes(String azp, String utilisateur) {
        return jwt().jwt(j -> j.claim("azp", azp).claim("preferred_username", utilisateur))
                .authorities(new SimpleGrantedAuthority("ROLE_DIFFUSION_CAMPAGNES"));
    }

    @Test
    void leCompteDeServiceCampagnesNeChangeQueLeContenuDesEcrans() throws Exception {
        var compte = compteCampagnes("campagne-service", "service-account-campagne-service");
        String contenu = "{\"porteurCode\":\"TN-SOU-001\",\"type\":\"CHANGER_CONTENU_ECRAN\",\"parametres\":{\"contenuId\":\"camp-5\"}}";
        mvc.perform(post("/api/commandes").with(compte).contentType(MediaType.APPLICATION_JSON).content(contenu))
                .andExpect(status().isCreated());
        // tout autre type de commande lui est refusé
        mvc.perform(post("/api/commandes").with(compte).contentType(MediaType.APPLICATION_JSON).content(CORPS))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/commandes").with(compte).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"porteurCode\":\"TN-SOU-001\",\"type\":\"REDEMARRER_COEUR\",\"parametres\":{\"coeur\":\"ECRAN\"}}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/commandes").with(compte)).andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals(1, envoi.envoyees.size());
    }

    @Test
    void leRoleTechniqueSeulNeSuffitPas() throws Exception {
        String contenu = "{\"porteurCode\":\"TN-SOU-001\",\"type\":\"CHANGER_CONTENU_ECRAN\",\"parametres\":{\"contenuId\":\"camp-5\"}}";
        // mauvais client ou mauvais compte, même avec le rôle technique
        mvc.perform(post("/api/commandes").with(compteCampagnes("simulateur", "service-account-campagne-service"))
                .contentType(MediaType.APPLICATION_JSON).content(contenu)).andExpect(status().isForbidden());
        mvc.perform(post("/api/commandes").with(compteCampagnes("campagne-service", "un.utilisateur"))
                .contentType(MediaType.APPLICATION_JSON).content(contenu)).andExpect(status().isForbidden());
        org.junit.jupiter.api.Assertions.assertEquals(0, envoi.envoyees.size());
    }

    @Test
    void niModificationNiSuppression() throws Exception {
        mvc.perform(put("/api/commandes/1").with(role("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/commandes/1").with(role("ADMIN"))).andExpect(status().isForbidden());
    }
}
