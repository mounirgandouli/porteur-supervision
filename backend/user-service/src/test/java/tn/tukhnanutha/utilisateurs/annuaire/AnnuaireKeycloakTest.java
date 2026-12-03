package tn.tukhnanutha.utilisateurs.annuaire;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.utilisateurs.domaine.Compte;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.OperationRefuseeException;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withCreatedEntity;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Les appels exacts faits à l'API d'administration de Keycloak (sans Keycloak : serveur simulé). */
class AnnuaireKeycloakTest {

    private static final String ADMIN = "http://keycloak/admin/realms/tukhnanutha";

    private MockRestServiceServer keycloak;
    private AnnuaireKeycloak annuaire;

    @BeforeEach
    void preparer() {
        RestClient.Builder builder = RestClient.builder();
        keycloak = MockRestServiceServer.bindTo(builder).build();
        FournisseurJeton jetons = new FournisseurJeton() {
            @Override
            public String jeton() {
                return "jeton-de-service";
            }

            @Override
            public void invalider() {
            }
        };
        annuaire = new AnnuaireKeycloak(builder,
                new AnnuaireProperties("http://keycloak", "tukhnanutha", "gestion-utilisateurs", "secret"), jetons);
    }

    private void roleLu(String nom) {
        keycloak.expect(once(), requestTo(ADMIN + "/roles/" + nom)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"id-" + nom + "\",\"name\":\"" + nom + "\"}", MediaType.APPLICATION_JSON));
    }

    @Test
    void creerUnResponsableAvecMotDePasseTemporaireEtRole() {
        keycloak.expect(once(), requestTo(ADMIN + "/users"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer jeton-de-service"))
                .andExpect(jsonPath("$.username").value("resp.axgen"))
                .andExpect(jsonPath("$.email").value("resp.axgen@demo.tn"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.attributes.filiale[0]").value("AXGEN"))
                .andExpect(jsonPath("$.credentials[0].type").value("password"))
                .andExpect(jsonPath("$.credentials[0].value").value("Tmp-Mdp#2026"))
                .andExpect(jsonPath("$.credentials[0].temporary").value(true))
                .andRespond(withCreatedEntity(URI.create(ADMIN + "/users/nouvel-id")));
        roleLu("RESPONSABLE_FILIALE");
        keycloak.expect(once(), requestTo(ADMIN + "/users/nouvel-id/role-mappings/realm"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$[0].name").value("RESPONSABLE_FILIALE"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        String id = annuaire.creer("resp.axgen", "Aya", "Responsable AXGEN", "resp.axgen@demo.tn",
                RoleMetier.RESPONSABLE_FILIALE, Filiale.AXGEN, "Tmp-Mdp#2026");

        assertEquals("nouvel-id", id);
        keycloak.verify();
    }

    @Test
    void unIdentifiantDejaPrisDonneUneOperationRefusee() {
        keycloak.expect(once(), requestTo(ADMIN + "/users")).andRespond(withStatus(HttpStatus.CONFLICT));
        var e = assertThrows(OperationRefuseeException.class, () -> annuaire.creer("admin", "A", "B", "a@b.tn",
                RoleMetier.OPERATEUR, null, "x"));
        assertEquals("L'identifiant ou l'email est déjà utilisé", e.getMessage());
    }

    @Test
    void changerDeRoleRetireLAncienRoleMetierSeulementEtMetAJourLaFiliale() {
        keycloak.expect(once(), requestTo(ADMIN + "/users/u1/role-mappings/realm")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        [{"id":"r1","name":"OPERATEUR"},{"id":"r2","name":"default-roles-tukhnanutha"}]""",
                        MediaType.APPLICATION_JSON));
        keycloak.expect(once(), requestTo(ADMIN + "/users/u1/role-mappings/realm")).andExpect(method(HttpMethod.DELETE))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("OPERATEUR"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        roleLu("RESPONSABLE_FILIALE");
        keycloak.expect(once(), requestTo(ADMIN + "/users/u1/role-mappings/realm")).andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        keycloak.expect(once(), requestTo(ADMIN + "/users/u1")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":"u1","username":"omar","enabled":true,"requiredActions":[],"attributes":{"locale":["fr"]}}""",
                        MediaType.APPLICATION_JSON));
        keycloak.expect(once(), requestTo(ADMIN + "/users/u1")).andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.attributes.filiale[0]").value("TPUB"))
                .andExpect(jsonPath("$.attributes.locale[0]").value("fr"))
                .andExpect(jsonPath("$.requiredActions").isArray())
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        annuaire.changerRole("u1", RoleMetier.RESPONSABLE_FILIALE, Filiale.TPUB);
        keycloak.verify();
    }

    @Test
    void desactiverRenvoieLaRepresentationCompleteAvecEnabledFaux() {
        keycloak.expect(once(), requestTo(ADMIN + "/users/u2")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"u2\",\"username\":\"tarek\",\"enabled\":true,\"email\":\"t@demo.tn\"}",
                        MediaType.APPLICATION_JSON));
        keycloak.expect(once(), requestTo(ADMIN + "/users/u2")).andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.email").value("t@demo.tn"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        annuaire.activer("u2", false);
        keycloak.verify();
    }

    @Test
    void reinitialiserImposeUnMotDePasseTemporaire() {
        keycloak.expect(once(), requestTo(ADMIN + "/users/u3/reset-password")).andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.type").value("password"))
                .andExpect(jsonPath("$.value").value("Nouveau#2026"))
                .andExpect(jsonPath("$.temporary").value(true))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        annuaire.definirMotDePasseTemporaire("u3", "Nouveau#2026");
        keycloak.verify();
    }

    @Test
    void laListeAssocieLesRolesEtIgnoreLesComptesDeService() {
        for (RoleMetier role : RoleMetier.values()) {
            String membres = switch (role) {
                case ADMIN -> "[{\"id\":\"a\"}]";
                case RESPONSABLE_FILIALE -> "[{\"id\":\"r\"}]";
                default -> "[]";
            };
            keycloak.expect(once(), requestTo(ADMIN + "/roles/" + role.name() + "/users?max=1000&briefRepresentation=true"))
                    .andRespond(withSuccess(membres, MediaType.APPLICATION_JSON));
        }
        keycloak.expect(once(), requestTo(ADMIN + "/users?max=1000&briefRepresentation=false"))
                .andRespond(withSuccess("""
                        [{"id":"a","username":"admin","enabled":true,"createdTimestamp":1793318400000},
                         {"id":"r","username":"resp.tpub","enabled":false,"attributes":{"filiale":["TPUB"]}},
                         {"id":"x","username":"sans.role","enabled":true},
                         {"id":"s","username":"service-account-simulateur","enabled":true}]""", MediaType.APPLICATION_JSON));

        List<Compte> comptes = annuaire.lister();

        assertEquals(List.of("admin", "resp.tpub", "sans.role"), comptes.stream().map(Compte::identifiant).toList());
        assertEquals(RoleMetier.ADMIN, comptes.get(0).role());
        assertNotNull(comptes.get(0).creeLe());
        assertEquals(RoleMetier.RESPONSABLE_FILIALE, comptes.get(1).role());
        assertEquals(Filiale.TPUB, comptes.get(1).filiale());
        assertFalse(comptes.get(1).actif());
        assertNull(comptes.get(2).role());
    }
}
