package tn.tukhnanutha.parc.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Configuration manquante ou invalide : message d'erreur clair au démarrage, sans valeur secrète. */
class ConfigurationMqttTest {
    @Test void sansMotDePasseDAdministrationLeDemarrageEstRefuseAvecLeNomDeLaVariable() {
        var e = assertThrows(IllegalStateException.class,
            () -> new AdministrationDynamique("ssl://localhost:8883", "parc-service", "", "", new ObjectMapper()));
        assertTrue(e.getMessage().contains("MQTT_PARC_MOT_DE_PASSE"));
        assertTrue(e.getMessage().contains("docs/mqtt.md"));
    }

    @Test void uneCleDeLongueurIncorrecteEstRefusee() {
        assertThrows(IllegalArgumentException.class, () -> new CoffreMqtt("AAAA"));
    }

    @Test void uneVersionDeCleInvalideEstRefusee() {
        String cle = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        assertThrows(IllegalArgumentException.class, () -> new CoffreMqtt(cle, "v 1", ""));
        assertThrows(IllegalArgumentException.class, () -> new CoffreMqtt(cle, "2", "pas-de-deux-points"));
    }

    @Test void uneAutoriteDeCertificationIllisibleDonneUnMessageSansDetailInterne() {
        var e = assertThrows(IllegalStateException.class, () -> FabriqueTls.depuis("/inexistant/ca.crt"));
        assertTrue(e.getMessage().contains("Autorité de certification MQTT illisible"));
    }

    @Test void unSecretChiffreAvecUneAutreIdentiteNEstPasLisible() {
        CoffreMqtt coffre = new CoffreMqtt(java.util.Base64.getEncoder().encodeToString(new byte[32]));
        String chiffre = coffre.chiffrer("TN-SOU-001", "secret");
        assertEquals("secret", coffre.dechiffrer("TN-SOU-001", chiffre));
        assertThrows(IllegalStateException.class, () -> coffre.dechiffrer("TN-SFX-002", chiffre),
            "le code est une donnée authentifiée : deux secrets ne peuvent pas être échangés");
    }
}
