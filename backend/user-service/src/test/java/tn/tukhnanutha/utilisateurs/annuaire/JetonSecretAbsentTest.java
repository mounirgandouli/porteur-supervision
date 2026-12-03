package tn.tukhnanutha.utilisateurs.annuaire;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secret du compte de service absent : message clair, aucun appel à Keycloak. */
class JetonSecretAbsentTest {
    @Test
    void sansSecretLeMessageNommeLaVariableSansAppelReseau() {
        for (String secret : new String[]{null, "", "   "}) {
            var jetons = new JetonClientCredentials(RestClient.builder(),
                    new AnnuaireProperties("http://keycloak.invalide", "tukhnanutha", "gestion-utilisateurs", secret));
            var e = assertThrows(IllegalStateException.class, jetons::jeton);
            assertTrue(e.getMessage().contains("GESTION_UTILISATEURS_CLIENT_SECRET"));
            assertEquals(-1, e.getMessage().indexOf("keycloak.invalide"));
        }
    }
}
