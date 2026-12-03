package tn.tukhnanutha.parc.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.parc.mqtt.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ParcControllerTest.ConfigTest.class)
class IdentifiantsMqttTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IdentifiantsMqttRepository identifiants;
    @Autowired PublicateurMemoire evenements;
    @MockBean AdministrationMqtt broker;

    private String creer() throws Exception {
        String code = "TN-MQTT-" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String corps = """
            {"code":"%s","type":"C","ville":"Sousse","latitude":35.8,"longitude":10.6,
            "dateMiseEnServicePrevue":"2026-11-15"}
            """.formatted(code);
        return mvc.perform(post("/api/parc/porteurs").contentType(MediaType.APPLICATION_JSON).content(corps))
            .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
            .andReturn().getResponse().getContentAsString();
    }
    private org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor simulateur() {
        return jwt().jwt(j -> j.claim("azp", "simulateur").claim("preferred_username", "service-account-simulateur"))
            .authorities(new SimpleGrantedAuthority("ROLE_IDENTIFIANTS_MQTT"));
    }
    @Test void secretUniqueChiffreEtAbsentDesLecturesEtEvenements() throws Exception {
        var cree = json.readTree(creer());
        String code = cree.path("code").asText(), secret = cree.path("motDePasseMqtt").asText();
        assertTrue(secret.length() >= 40, "Secret aléatoire requis");
        assertFalse(identifiants.findById(code).orElseThrow().getSecretChiffre().contains(secret));
        mvc.perform(get("/api/parc/porteurs/" + code)).andExpect(jsonPath("$.motDePasseMqtt").doesNotExist());
        mvc.perform(get("/api/parc/porteurs")).andExpect(jsonPath("$[*].motDePasseMqtt").isEmpty());
        // La sérialisation du contrat événementiel ne contient jamais le secret.
        assertFalse(json.writeValueAsString(evenements.dernier()).contains(secret));
        String acces = mvc.perform(get("/interne/mqtt/porteurs/" + code).with(simulateur()))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andReturn().getResponse().getContentAsString();
        assertTrue(secret.equals(json.readTree(acces).path("motDePasse").asText()), "Secret interne cohérent");
    }
    @Test void utilisateursEtRoleSeulNeDonnentPasAcces() throws Exception {
        String code = json.readTree(creer()).path("code").asText();
        for (String role : new String[]{"ADMIN","OPERATEUR","DIRECTION","RESPONSABLE_FILIALE","TECHNICIEN","SIMULATEUR","IDENTIFIANTS_MQTT"}) {
            mvc.perform(get("/interne/mqtt/porteurs/" + code).with(jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_" + role)))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/interne/mqtt/porteurs/" + code).with(jwt().jwt(j -> j.claim("azp","simulateur")
            .claim("preferred_username","admin")).authorities(new SimpleGrantedAuthority("ROLE_IDENTIFIANTS_MQTT"))))
            .andExpect(status().isForbidden());
    }
    @Test void retraitEffaceLeSecretEtRevoqueLeCompte() throws Exception {
        String code = json.readTree(creer()).path("code").asText();
        mvc.perform(post("/api/parc/porteurs/" + code + "/retrait").contentType(MediaType.APPLICATION_JSON)
            .content("{\"motif\":\"Fin de démonstration\"}")).andExpect(status().isOk());
        verify(broker).supprimer(code);
        assertNull(identifiants.findById(code).orElseThrow().getSecretChiffre());
        mvc.perform(get("/interne/mqtt/porteurs/" + code).with(simulateur())).andExpect(status().isNotFound());
    }
    @Test void retraitRefuseSiLaRevocationNestPasConfirmee() throws Exception {
        String code = json.readTree(creer()).path("code").asText();
        doThrow(new BrokerIndisponibleException()).when(broker).supprimer(code);
        mvc.perform(post("/api/parc/porteurs/" + code + "/retrait").contentType(MediaType.APPLICATION_JSON)
            .content("{\"motif\":\"Fin de démonstration\"}")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/parc/porteurs/" + code)).andExpect(jsonPath("$.statut").value("PLANIFIE"));
        assertNotNull(identifiants.findById(code).orElseThrow().getSecretChiffre());
    }
    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "MQTT_TEST_BROKER", matches = ".+")
    void retraitRestRevoqueEffectivementLeCompteDuBrokerReel() throws Exception {
        var cree = json.readTree(creer());
        String code = cree.path("code").asText(), secret = cree.path("motDePasseMqtt").asText();
        var administration = new AdministrationDynamique(System.getenv("MQTT_TEST_BROKER"),
            "parc-service", System.getenv("MQTT_PARC_MOT_DE_PASSE"), json);
        administration.assurer(code, secret);
        doAnswer(appel -> { administration.supprimer(code); return null; }).when(broker).supprimer(code);
        var client = new org.eclipse.paho.client.mqttv3.MqttClient(System.getenv("MQTT_TEST_BROKER"),
            "retrait-" + java.util.UUID.randomUUID());
        var options = new org.eclipse.paho.client.mqttv3.MqttConnectOptions();
        options.setUserName(code); options.setPassword(secret.toCharArray()); options.setConnectionTimeout(3);
        try {
            client.connect(options);
            mvc.perform(post("/api/parc/porteurs/" + code + "/retrait").contentType(MediaType.APPLICATION_JSON)
                .content("{\"motif\":\"Retrait avec révocation réelle\"}")).andExpect(status().isOk());
            // Une nouvelle connexion avec le même couple est refusée après le retrait REST.
            var nouveau = new org.eclipse.paho.client.mqttv3.MqttClient(System.getenv("MQTT_TEST_BROKER"),
                "reconnexion-" + java.util.UUID.randomUUID());
            try { assertThrows(org.eclipse.paho.client.mqttv3.MqttException.class, () -> nouveau.connect(options)); }
            finally { nouveau.close(); }
            assertNull(identifiants.findById(code).orElseThrow().getSecretChiffre());
        } finally {
            if (client.isConnected()) client.disconnect();
            client.close();
            administration.supprimer(code);
        }
    }
}
