package tn.tukhnanutha.utilisateurs.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API de gestion des comptes : droits (ADMIN seulement), validations, protections, mots de passe temporaires. */
@SpringBootTest
@AutoConfigureMockMvc
class UtilisateurControllerTest {

    private static final String ADMIN_ID = "id-admin";

    @TestConfiguration
    static class ConfigTest {
        @Bean
        @Primary
        AnnuaireMemoire annuaireTest() {
            return new AnnuaireMemoire();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired AnnuaireMemoire annuaire;

    @BeforeEach
    void preparer() {
        annuaire.vider();
        annuaire.ajouter(ADMIN_ID, "admin", RoleMetier.ADMIN, null);
        annuaire.ajouter("id-op", "operateur", RoleMetier.OPERATEUR, null);
    }

    /** L'administrateur connecté : le « sub » du jeton est son identifiant Keycloak. */
    private static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject(ADMIN_ID).claim("preferred_username", "admin"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private ResultActions creer(String corps) throws Exception {
        return mvc.perform(post("/api/utilisateurs").with(admin()).contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    @Test
    void seulLAdminAccedeALaGestionDesComptes() throws Exception {
        mvc.perform(get("/api/utilisateurs")).andExpect(status().isUnauthorized());
        for (String r : new String[]{"OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION", "SIMULATEUR"}) {
            mvc.perform(get("/api/utilisateurs").with(role(r))).andExpect(status().isForbidden());
            mvc.perform(post("/api/utilisateurs/id-op/mot-de-passe-temporaire").with(role(r))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/utilisateurs").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].identifiant").value("admin"));
    }

    @Test
    void lesTechniciensActifsSontVisiblesDesOperateurs() throws Exception {
        annuaire.ajouter("id-t1", "technicien", RoleMetier.TECHNICIEN, null);
        annuaire.ajouter("id-t2", "ancien.tech", RoleMetier.TECHNICIEN, null);
        annuaire.activer("id-t2", false);
        for (var jeton : List.of(admin(), role("OPERATEUR"))) {
            mvc.perform(get("/api/utilisateurs/techniciens").with(jeton))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].identifiant").value("technicien"))
                    .andExpect(jsonPath("$[0].id").value("id-t1"))
                    .andExpect(jsonPath("$[0].email").doesNotExist());
        }
        for (String r : new String[]{"RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"}) {
            mvc.perform(get("/api/utilisateurs/techniciens").with(role(r))).andExpect(status().isForbidden());
        }
    }

    @Test
    void creerUnResponsableRenvoieUnMotDePasseTemporaire() throws Exception {
        String reponse = creer("""
                {"identifiant": "Resp.Axgen", "prenom": "Aya", "nom": "Ben Salah", "email": "aya@demo.tn",
                 "role": "RESPONSABLE_FILIALE", "filiale": "AXGEN"}""")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/utilisateurs/id-1")))
                .andExpect(jsonPath("$.utilisateur.identifiant").value("resp.axgen"))
                .andExpect(jsonPath("$.utilisateur.role").value("RESPONSABLE_FILIALE"))
                .andExpect(jsonPath("$.utilisateur.filiale").value("AXGEN"))
                .andExpect(jsonPath("$.utilisateur.actif").value(true))
                .andReturn().getResponse().getContentAsString();

        String motDePasse = annuaire.motsDePasseTemporaires.get("id-1");
        assertEquals(14, motDePasse.length());
        org.junit.jupiter.api.Assertions.assertTrue(reponse.contains(motDePasse), "le mot de passe est renvoyé une fois");
    }

    @Test
    void laFilialeEstObligatoirePourUnResponsableEtIgnoreeSinon() throws Exception {
        creer("""
                {"identifiant": "resp.x", "prenom": "R", "nom": "X", "email": "x@demo.tn", "role": "RESPONSABLE_FILIALE"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Un responsable de filiale doit avoir une filiale"));
        creer("""
                {"identifiant": "tech2", "prenom": "T", "nom": "Deux", "email": "t2@demo.tn", "role": "TECHNICIEN",
                 "filiale": "TPUB"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.utilisateur.filiale").doesNotExist());
    }

    @Test
    void uneSaisieInvalideOuUnIdentifiantPrisEstRefuse() throws Exception {
        creer("""
                {"identifiant": "A B", "prenom": "", "nom": "N", "email": "pas-un-email", "role": "OPERATEUR"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("l'email n'est pas valide")))
                .andExpect(jsonPath("$.detail", containsString("le prénom est obligatoire")))
                .andExpect(jsonPath("$.detail", containsString("l'identifiant fait 3 à 50 caractères")));
        creer("""
                {"identifiant": "x", "prenom": "P", "nom": "N", "email": "p@demo.tn", "role": "SIMULATEUR"}""")
                .andExpect(status().isBadRequest());
        creer("""
                {"identifiant": "operateur", "prenom": "O", "nom": "P", "email": "autre@demo.tn", "role": "OPERATEUR"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("L'identifiant ou l'email est déjà utilisé"));
    }

    @Test
    void changerLeRoleEtLaFiliale() throws Exception {
        mvc.perform(put("/api/utilisateurs/id-op").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"RESPONSABLE_FILIALE\", \"filiale\": \"TPUB\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("RESPONSABLE_FILIALE"))
                .andExpect(jsonPath("$.filiale").value("TPUB"));
        mvc.perform(put("/api/utilisateurs/id-op").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"DIRECTION\", \"filiale\": \"TPUB\"}"))
                .andExpect(jsonPath("$.role").value("DIRECTION"))
                .andExpect(jsonPath("$.filiale").doesNotExist());
        assertNull(annuaire.comptes.get("id-op").filiale(), "la filiale disparaît hors responsable");
    }

    @Test
    void unAdminNeSeRetirePasSonRoleNiNeSeDesactive() throws Exception {
        mvc.perform(put("/api/utilisateurs/" + ADMIN_ID).with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"OPERATEUR\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Vous ne pouvez pas retirer votre propre rôle ADMIN"));
        mvc.perform(post("/api/utilisateurs/" + ADMIN_ID + "/desactiver").with(admin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Vous ne pouvez pas désactiver votre propre compte"));
        assertEquals(RoleMetier.ADMIN, annuaire.comptes.get(ADMIN_ID).role());
    }

    @Test
    void desactiverPuisReactiverSansJamaisSupprimer() throws Exception {
        mvc.perform(post("/api/utilisateurs/id-op/desactiver").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actif").value(false));
        assertFalse(annuaire.comptes.get("id-op").actif());
        mvc.perform(post("/api/utilisateurs/id-op/reactiver").with(admin()))
                .andExpect(jsonPath("$.actif").value(true));

        mvc.perform(delete("/api/utilisateurs/id-op").with(admin())).andExpect(status().isMethodNotAllowed());
        assertEquals(2, annuaire.comptes.size(), "aucune suppression possible");
    }

    @Test
    void reinitialiserDonneUnNouveauMotDePasseTemporaire() throws Exception {
        annuaire.motsDePasseTemporaires.put("id-op", "ancien");
        mvc.perform(post("/api/utilisateurs/id-op/mot-de-passe-temporaire").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.utilisateur.identifiant").value("operateur"))
                .andExpect(jsonPath("$.motDePasseTemporaire").value(org.hamcrest.Matchers.hasLength(14)));
        assertNotEquals("ancien", annuaire.motsDePasseTemporaires.get("id-op"));
    }

    @Test
    void unCompteInconnuDonne404() throws Exception {
        mvc.perform(post("/api/utilisateurs/inconnu/desactiver").with(admin())).andExpect(status().isNotFound());
        mvc.perform(put("/api/utilisateurs/inconnu").with(admin()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\": \"TECHNICIEN\"}")).andExpect(status().isNotFound());
    }

    @Test
    void lesFilialesAcceptees() {
        assertEquals(7, Filiale.values().length);
    }

    // ------------------------------------------------------------------ Keycloak refuse ou ne répond pas

    private static RuntimeException refus403() {
        return org.springframework.web.client.HttpClientErrorException.create(org.springframework.http.HttpStatus.FORBIDDEN,
                "Forbidden", org.springframework.http.HttpHeaders.EMPTY,
                "{\"error\":\"HTTP 403 Forbidden\",\"detail\":\"secret-interne\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void unRefus403DeKeycloakEstExpliqueCommeUnManqueDeDroitsPasCommeUnePanne() throws Exception {
        annuaire.panne = refus403();
        mvc.perform(get("/api/utilisateurs").with(admin()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail", containsString("droits requis")))
                .andExpect(jsonPath("$.detail", org.hamcrest.Matchers.not(containsString("ne répond pas"))))
                .andExpect(jsonPath("$.detail", org.hamcrest.Matchers.not(containsString("secret-interne"))));
        creer("{\"identifiant\":\"nouveau\",\"prenom\":\"N\",\"nom\":\"O\",\"email\":\"n@demo.tn\",\"role\":\"OPERATEUR\"}")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail", containsString("droits requis")));
    }

    @Test
    void keycloakInjoignableGardeLeMessageDIndisponibilite() throws Exception {
        annuaire.panne = new org.springframework.web.client.ResourceAccessException("Connection refused");
        mvc.perform(get("/api/utilisateurs").with(admin()))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail", containsString("ne répond pas")));
    }
}
