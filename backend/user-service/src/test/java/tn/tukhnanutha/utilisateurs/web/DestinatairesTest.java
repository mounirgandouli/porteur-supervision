package tn.tukhnanutha.utilisateurs.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /interne/destinataires : réservé au compte de service du service Incidents, aucun utilisateur n'y accède. */
@SpringBootTest
@AutoConfigureMockMvc
class DestinatairesTest {

    @TestConfiguration
    static class ConfigTest {
        @Bean
        @Primary
        AnnuaireMemoire annuaireDestinatairesTest() {
            return new AnnuaireMemoire();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired AnnuaireMemoire annuaire;

    @BeforeEach
    void preparer() {
        annuaire.vider();
        annuaire.ajouter("a", "operateur", RoleMetier.OPERATEUR, null);
        annuaire.ajouter("b", "operateur2", RoleMetier.OPERATEUR, null);
        annuaire.ajouter("c", "ancien.op", RoleMetier.OPERATEUR, null);
        annuaire.activer("c", false);
        annuaire.ajouter("d", "resp.tpot", RoleMetier.RESPONSABLE_FILIALE, Filiale.TPOT);
        annuaire.ajouter("e", "resp.tpub", RoleMetier.RESPONSABLE_FILIALE, Filiale.TPUB);
        annuaire.ajouter("f", "direction", RoleMetier.DIRECTION, null);
        annuaire.ajouter("g", "admin", RoleMetier.ADMIN, null);
    }

    private static JwtRequestPostProcessor serviceIncidents() {
        return jwt().jwt(j -> j.claim("azp", "incident-service").claim("preferred_username", "service-account-incident-service"))
                .authorities(new SimpleGrantedAuthority("ROLE_DESTINATAIRES_NOTIFICATION"));
    }

    @Test
    void aucunUtilisateurNyAccedeMemeAdmin() throws Exception {
        mvc.perform(get("/interne/destinataires").param("role", "OPERATEUR")).andExpect(status().isUnauthorized());
        for (String role : new String[]{"ADMIN", "OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION", "SIMULATEUR",
                "IDENTIFIANTS_MQTT"}) {
            mvc.perform(get("/interne/destinataires").param("role", "OPERATEUR")
                            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void leRoleTechniqueSeulNeSuffitPasIlFautLeBonClientEtLeBonCompte() throws Exception {
        var autreClient = jwt().jwt(j -> j.claim("azp", "simulateur").claim("preferred_username", "service-account-incident-service"))
                .authorities(new SimpleGrantedAuthority("ROLE_DESTINATAIRES_NOTIFICATION"));
        var autreCompte = jwt().jwt(j -> j.claim("azp", "incident-service").claim("preferred_username", "admin"))
                .authorities(new SimpleGrantedAuthority("ROLE_DESTINATAIRES_NOTIFICATION"));
        var sansRole = jwt().jwt(j -> j.claim("azp", "incident-service").claim("preferred_username", "service-account-incident-service"));
        for (var jeton : new JwtRequestPostProcessor[]{autreClient, autreCompte, sansRole}) {
            mvc.perform(get("/interne/destinataires").param("role", "OPERATEUR").with(jeton)).andExpect(status().isForbidden());
        }
    }

    @Test
    void lesOperateursActifsAvecAdresseSontRenvoyesSansRienDeSensible() throws Exception {
        mvc.perform(get("/interne/destinataires").param("role", "OPERATEUR").with(serviceIncidents()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].identifiant").value("operateur"))
                .andExpect(jsonPath("$[0].email").value("operateur@demo.tn"))
                .andExpect(jsonPath("$[0].role").value("OPERATEUR"))
                .andExpect(jsonPath("$[0].id").doesNotExist())
                .andExpect(jsonPath("$[0].actif").doesNotExist());
    }

    @Test
    void laFilialeRestreintLesResponsables() throws Exception {
        mvc.perform(get("/interne/destinataires").param("role", "RESPONSABLE_FILIALE").param("filiale", "TPOT").with(serviceIncidents()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].identifiant").value("resp.tpot"))
                .andExpect(jsonPath("$[0].filiale").value("TPOT"));
        mvc.perform(get("/interne/destinataires").param("role", "DIRECTION").with(serviceIncidents()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].identifiant").value("direction"));
    }

    @Test
    void unParametreInvalideOuAbsentEstRefuse() throws Exception {
        mvc.perform(get("/interne/destinataires").param("role", "PIRATE").with(serviceIncidents())).andExpect(status().isBadRequest());
        mvc.perform(get("/interne/destinataires").with(serviceIncidents())).andExpect(status().isBadRequest());
    }
}
