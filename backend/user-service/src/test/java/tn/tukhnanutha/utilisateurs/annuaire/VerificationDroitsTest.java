package tn.tukhnanutha.utilisateurs.annuaire;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Cas d'une migration de secrets : le jeton du compte de service est valide mais ne porte plus les rôles
 * realm-management (Keycloak répond alors 403 et la page Utilisateurs reste sur « Chargement… »).
 */
class VerificationDroitsTest {

    /** JWT non signé (le service ne vérifie pas son propre jeton : il en lit seulement les rôles). */
    static String jeton(String... rolesRealmManagement) {
        String roles = String.join("\",\"", rolesRealmManagement);
        String charge = rolesRealmManagement.length == 0
                ? "{\"azp\":\"gestion-utilisateurs\",\"realm_access\":{\"roles\":[\"default-roles-tukhnanutha\"]},"
                + "\"resource_access\":{\"account\":{\"roles\":[\"manage-account\"]}}}"
                : "{\"azp\":\"gestion-utilisateurs\",\"resource_access\":{\"realm-management\":{\"roles\":[\"" + roles + "\"]}}}";
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + b64.encodeToString(charge.getBytes(StandardCharsets.UTF_8)) + ".signature";
    }

    static final String TOUS = "manage-users,view-users,query-users,view-realm,query-groups";

    static String[] roles(String liste) {
        return liste.isEmpty() ? new String[0] : liste.split(",");
    }

    /** Fournisseur de jetons scriptable ; compte les invalidations. */
    static class JetonsDeTest implements FournisseurJeton {
        String jeton;
        RuntimeException erreur;
        int demandes;
        int invalidations;

        @Override
        public String jeton() {
            demandes++;
            if (erreur != null) {
                throw erreur;
            }
            return jeton;
        }

        @Override
        public void invalider() {
            invalidations++;
        }
    }

    static class HorlogeMobile extends Clock {
        Instant maintenant = Instant.parse("2026-11-04T10:00:00Z");

        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return maintenant; }
    }

    // ------------------------------------------------------------------ lecture des rôles du jeton

    @Test
    void unJetonCompletNeManquePasDeRole() {
        assertEquals(Set.of(), DroitsCompteDeService.manquants(jeton(roles(TOUS))));
    }

    @Test
    void lesRolesManquantsSontNommesEtTries() {
        assertEquals(Set.of("manage-users", "query-users", "view-realm"),
                DroitsCompteDeService.manquants(jeton("view-users")));
        assertEquals(DroitsCompteDeService.REQUIS, DroitsCompteDeService.manquants(jeton()),
                "jeton sans resource_access.realm-management : le cas observé après la migration");
    }

    @Test
    void unJetonIllisibleEstRefuseSansFuiteDeSonContenu() {
        for (String mauvais : new String[]{null, "", "pas-un-jwt", "a.%%%.c", "a." + Base64.getUrlEncoder().encodeToString("pas du json".getBytes()) + ".c"}) {
            assertThrows(IllegalArgumentException.class, () -> DroitsCompteDeService.manquants(mauvais), String.valueOf(mauvais));
        }
    }

    // ------------------------------------------------------------------ vérification

    @Test
    void lesRolesPresentsDonnentUnEtatSain() {
        var jetons = new JetonsDeTest();
        jetons.jeton = jeton(roles(TOUS));
        var r = new VerificationDroits(jetons, new HorlogeMobile(), true).verifier();
        assertTrue(r.ok());
        assertEquals(0, jetons.invalidations);
    }

    @Test
    void lesRolesManquantsSontDetectesEtLeJetonEnCacheEstOublie() {
        var jetons = new JetonsDeTest();
        jetons.jeton = jeton("view-users");
        var r = new VerificationDroits(jetons, new HorlogeMobile(), true).verifier();
        assertFalse(r.ok());
        assertEquals(Set.of("manage-users", "query-users", "view-realm"), r.rolesManquants());
        assertTrue(r.message().contains("manage-users") && r.message().contains("docs/securite.md"), r.message());
        assertEquals(1, jetons.invalidations, "sinon le jeton sans rôles resterait en cache après la réparation");
    }

    @Test
    void unSecretRefuseParKeycloakEstExpliqueSansLeReveler() {
        var jetons = new JetonsDeTest();
        jetons.erreur = HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "Unauthorized", HttpHeaders.EMPTY,
                "{\"error\":\"unauthorized_client\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        var r = new VerificationDroits(jetons, new HorlogeMobile(), true).verifier();
        assertFalse(r.ok());
        assertTrue(r.message().contains("GESTION_UTILISATEURS_CLIENT_SECRET") && r.message().contains("401"), r.message());
        assertFalse(r.message().contains("unauthorized_client"), "le corps de la réponse de Keycloak n'est pas repris");
    }

    @Test
    void keycloakInjoignableOuSecretAbsentNeLevePasD_exceptionNiNeFaitEchouerLeDemarrage() {
        for (RuntimeException panne : List.of(new IllegalStateException("Secret du client gestion-utilisateurs absent"),
                new org.springframework.web.client.ResourceAccessException("Connection refused"))) {
            var jetons = new JetonsDeTest();
            jetons.erreur = panne;
            var verification = new VerificationDroits(jetons, new HorlogeMobile(), true);
            assertFalse(verification.verifier().ok());
            verification.auDemarrage();   // ne lève rien
        }
    }

    @Test
    void sansVerificationAuDemarrageAucunAppelNEstFait() {
        var jetons = new JetonsDeTest();
        jetons.jeton = jeton();
        new VerificationDroits(jetons, new HorlogeMobile(), false).auDemarrage();
        assertEquals(0, jetons.demandes);
    }

    // ------------------------------------------------------------------ santé

    @Test
    void laSanteTombeEnDownAvecLaCauseEtSeRetablitUneFoisLesRolesRetablis() {
        var jetons = new JetonsDeTest();
        var horloge = new HorlogeMobile();
        jetons.jeton = jeton();                               // migration : plus aucun rôle
        var verification = new VerificationDroits(jetons, horloge, true);

        var sante = verification.health();
        assertEquals(Status.DOWN, sante.getStatus());
        assertTrue(String.valueOf(sante.getDetails().get("cause")).contains("realm-management"));

        jetons.jeton = jeton(roles(TOUS));                    // rôles rétablis dans Keycloak
        assertEquals(Status.DOWN, verification.health().getStatus(), "résultat gardé 60 s : pas d'appel à chaque sonde");
        assertEquals(1, jetons.demandes);

        horloge.maintenant = horloge.maintenant.plus(Duration.ofSeconds(61));
        assertEquals(Status.UP, verification.health().getStatus());
        assertEquals(2, jetons.demandes);
    }

    // ------------------------------------------------------------------ 403 : jeton oublié

    @Test
    void unRefus403FaitOublierLeJetonEnCachePourQueLaReparationSoitVueTout_deSuite() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer keycloak = MockRestServiceServer.bindTo(builder).build();
        JetonsDeTest jetons = new JetonsDeTest();
        jetons.jeton = "jeton-sans-roles";
        AnnuaireKeycloak annuaire = new AnnuaireKeycloak(builder,
                new AnnuaireProperties("http://keycloak", "tukhnanutha", "gestion-utilisateurs", "secret"), jetons);
        keycloak.expect(once(), requestTo("http://keycloak/admin/realms/tukhnanutha/roles/ADMIN/users?max=1000&briefRepresentation=true"))
                .andExpect(method(HttpMethod.GET)).andExpect(header("Authorization", "Bearer jeton-sans-roles"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"HTTP 403 Forbidden\"}"));

        var e = assertThrows(RestClientResponseException.class, annuaire::lister);
        assertEquals(403, e.getStatusCode().value());
        assertEquals(1, jetons.invalidations);
        keycloak.verify();
    }
}
