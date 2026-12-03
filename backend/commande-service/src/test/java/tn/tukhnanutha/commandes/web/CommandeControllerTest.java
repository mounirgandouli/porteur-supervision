package tn.tukhnanutha.commandes.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.tukhnanutha.commandes.depot.CommandeRepository;
import tn.tukhnanutha.commandes.mqtt.AccuseCommande;
import tn.tukhnanutha.commandes.service.CommandeService;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API et cycle de vie : envoi, accusés, expiration, refus. Les accusés MQTT sont injectés via le service. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ConfigTestCommandes.class, ConfigJetonAdmin.class})
class CommandeControllerTest {

    @Autowired MockMvc mvc;
    @Autowired CommandeService service;
    @Autowired CommandeRepository depot;
    @Autowired HorlogeReglable horloge;
    @Autowired Faux.Envoi envoi;
    @Autowired Faux.Etats etats;
    @Autowired Faux.Publicateur publicateur;
    @Autowired ObjectMapper json;

    @BeforeEach
    void preparer() {
        depot.deleteAll();
        envoi.vider();
        etats.vider();
        publicateur.publiees.clear();
        horloge.regler(ConfigTestCommandes.DEPART);
        etats.poser("TN-SOU-001", "A", "DEGRADE", "EN_SERVICE");
        etats.poser("TN-SOU-004", "D", "EN_SERVICE", "EN_SERVICE");
    }

    private ResultActions envoyer(String code, String type, String parametres) throws Exception {
        return mvc.perform(post("/api/commandes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"porteurCode\":\"" + code + "\",\"type\":\"" + type + "\",\"parametres\":" + parametres + "}"));
    }

    private long idDe(ResultActions resultat) throws Exception {
        return json.readTree(resultat.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private void accuse(String code, long id, String statut, String message) {
        service.recevoirAccuse(code, new AccuseCommande(id, statut, message, Instant.now()));
    }

    @Test
    void cycleCompletJusquAExecutee() throws Exception {
        var reponse = envoyer("tn-sou-001", "REDEMARRER_COEUR", "{\"coeur\":\"ecran\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.porteurCode").value("TN-SOU-001"))
                .andExpect(jsonPath("$.statut").value("ENVOYEE"))
                .andExpect(jsonPath("$.parametres.coeur").value("ECRAN"))
                .andExpect(jsonPath("$.auteur").value("admin"))
                .andExpect(jsonPath("$.dateEnvoi").value("2026-10-30T10:00:00Z"));
        long id = idDe(reponse);
        reponse.andExpect(header().string("Location", "/api/commandes/" + id));
        assertEquals(List.of("TN-SOU-001 " + id + " REDEMARRER_COEUR {coeur=ECRAN}"), envoi.envoyees);
        assertEquals("jeton-admin", etats.dernierJeton, "l'état du Porteur est lu avec le jeton de l'utilisateur");

        horloge.avancer(Duration.ofSeconds(1));
        accuse("TN-SOU-001", id, "ACCUSEE", "Commande reçue");
        mvc.perform(get("/api/commandes/" + id))
                .andExpect(jsonPath("$.statut").value("ACCUSEE"))
                .andExpect(jsonPath("$.dateAccuse").value("2026-10-30T10:00:01Z"));

        horloge.avancer(Duration.ofSeconds(3));
        accuse("TN-SOU-001", id, "EXECUTEE", "Écran redémarré : panne réparée");
        mvc.perform(get("/api/commandes/" + id))
                .andExpect(jsonPath("$.statut").value("EXECUTEE"))
                .andExpect(jsonPath("$.message").value("Écran redémarré : panne réparée"))
                .andExpect(jsonPath("$.dateFin").value("2026-10-30T10:00:04Z"));

        assertEquals(List.of("EN_ATTENTE", "ENVOYEE", "ACCUSEE", "EXECUTEE"), publicateur.statuts(id),
                "chaque changement de statut part sur Kafka");
    }

    @Test
    void lePorteurPeutSignalerUnEchec() throws Exception {
        long id = idDe(envoyer("TN-SOU-001", "MODE_ECONOMIE", "{\"actif\":true}").andExpect(status().isCreated()));
        accuse("TN-SOU-001", id, "ACCUSEE", "Commande reçue");
        accuse("TN-SOU-001", id, "ECHOUEE", "Échec simulé de l'exécution");
        mvc.perform(get("/api/commandes/" + id))
                .andExpect(jsonPath("$.statut").value("ECHOUEE"))
                .andExpect(jsonPath("$.message").value("Échec simulé de l'exécution"));
    }

    @Test
    void sansAccuseSous30SecondesLaCommandeExpire() throws Exception {
        long id = idDe(envoyer("TN-SOU-001", "REDEMARRER_COEUR", "{\"coeur\":\"ROUTEUR\"}"));

        horloge.avancer(Duration.ofSeconds(29));
        service.expirer();
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("ENVOYEE"));

        horloge.avancer(Duration.ofSeconds(1));
        service.expirer();
        service.expirer();
        mvc.perform(get("/api/commandes/" + id))
                .andExpect(jsonPath("$.statut").value("EXPIREE"))
                .andExpect(jsonPath("$.message").value("Aucun accusé du Porteur sous 30 s"))
                .andExpect(jsonPath("$.dateFin").value("2026-10-30T10:00:30Z"));

        accuse("TN-SOU-001", id, "ACCUSEE", "trop tard");
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("EXPIREE"));
        assertEquals(List.of("EN_ATTENTE", "ENVOYEE", "EXPIREE"), publicateur.statuts(id), "EXPIREE publiée une seule fois");
    }

    @Test
    void uneCommandeAccuseeSansResultatExpireApres2Minutes() throws Exception {
        long id = idDe(envoyer("TN-SOU-001", "REDEMARRER_COEUR", "{\"coeur\":\"CAPTEURS\"}"));
        accuse("TN-SOU-001", id, "ACCUSEE", "Commande reçue");
        horloge.avancer(Duration.ofSeconds(60));
        service.expirer();
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("ACCUSEE"));
        horloge.avancer(Duration.ofSeconds(60));
        service.expirer();
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("EXPIREE"));
    }

    @Test
    void unAccuseArriveAvantLaFinDeLEnvoiEstPrisEnCompte() throws Exception {
        envoi.pendantLEnvoi = (code, message) -> accuse(code, message.commandeId(), "ACCUSEE", "Commande reçue");
        long id = idDe(envoyer("TN-SOU-001", "MODE_ECONOMIE", "{\"actif\":false}")
                .andExpect(jsonPath("$.statut").value("ACCUSEE"))
                .andExpect(jsonPath("$.dateEnvoi").exists()));
        assertEquals(List.of("EN_ATTENTE", "ACCUSEE"), publicateur.statuts(id));
    }

    @Test
    void brokerInjoignableLaCommandeEchoueToutDeSuite() throws Exception {
        envoi.brokerEnPanne = true;
        envoyer("TN-SOU-001", "REDEMARRER_COEUR", "{\"coeur\":\"ECRAN\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("ECHOUEE"))
                .andExpect(jsonPath("$.message").value(containsString("Envoi impossible")));
    }

    @Test
    void refusSelonLEtatDuPorteurSansRienEnvoyer() throws Exception {
        etats.poser("TN-MAI-001", "A", "EN_SERVICE", "EN_MAINTENANCE");
        etats.poser("TN-RET-001", "A", "HORS_LIGNE", "RETIRE");
        etats.poser("TN-OFF-001", "B", "HORS_LIGNE", "EN_SERVICE");

        envoyer("TN-MAI-001", "MODE_ECONOMIE", "{\"actif\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Le Porteur TN-MAI-001 est en maintenance"));
        envoyer("TN-RET-001", "MODE_ECONOMIE", "{\"actif\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Le Porteur TN-RET-001 est retiré du parc"));
        envoyer("TN-OFF-001", "MODE_ECONOMIE", "{\"actif\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("hors ligne")));
        envoyer("TN-INCONNU", "MODE_ECONOMIE", "{\"actif\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Porteur TN-INCONNU inconnu, retiré ou sans télémétrie"));
        envoyer("TN-SOU-004", "CHANGER_CONTENU_ECRAN", "{\"contenuId\":\"promo\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Le Porteur TN-SOU-004 est de type D : il n'a pas d'écran"));
        envoyer("TN-SOU-004", "REDEMARRER_COEUR", "{\"coeur\":\"ECRAN\"}").andExpect(status().isConflict());

        assertTrue(envoi.envoyees.isEmpty());
        assertEquals(0, depot.count(), "une commande refusée n'est pas enregistrée");
        envoyer("TN-SOU-004", "REDEMARRER_COEUR", "{\"coeur\":\"ROUTEUR\"}").andExpect(status().isCreated());
    }

    @Test
    void parametresInvalides400() throws Exception {
        envoyer("TN-SOU-001", "REDEMARRER_COEUR", "{\"coeur\":\"MOTEUR\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Cœur à redémarrer attendu : ECRAN, ROUTEUR ou CAPTEURS"));
        envoyer("TN-SOU-001", "REDEMARRER_COEUR", "{}").andExpect(status().isBadRequest());
        envoyer("TN-SOU-001", "MODE_ECONOMIE", "{\"actif\":\"oui\"}").andExpect(status().isBadRequest());
        envoyer("TN-SOU-001", "CHANGER_CONTENU_ECRAN", "{\"contenuId\":\"<script>\"}").andExpect(status().isBadRequest());
        envoyer("TN-SOU-001", "ARRETER", "{}").andExpect(status().isBadRequest());
        envoyer("", "MODE_ECONOMIE", "{\"actif\":true}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Saisie invalide : Le code du Porteur est obligatoire"));
        assertEquals(0, depot.count());
    }

    @Test
    void serviceTelemetrieIndisponible503() throws Exception {
        etats.indisponible = true;
        envoyer("TN-SOU-001", "MODE_ECONOMIE", "{\"actif\":true}").andExpect(status().isServiceUnavailable());
    }

    @Test
    void lesAccusesIncoherentsSontIgnores() throws Exception {
        long id = idDe(envoyer("TN-SOU-001", "MODE_ECONOMIE", "{\"actif\":true}"));
        accuse("TN-AUTRE", id, "EXECUTEE", "un autre Porteur répond");
        accuse("TN-SOU-001", 999_999, "EXECUTEE", "commande inconnue");
        accuse("TN-SOU-001", id, "INCONNU", "statut inconnu");
        service.recevoirAccuse("TN-SOU-001", new AccuseCommande(null, "EXECUTEE", null, null));
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("ENVOYEE"));
    }

    @Test
    void unAccuseRecuSurLeTopicDUnAutrePorteurEstRejeteParLeClientMqtt() throws Exception {
        etats.poser("TN-SFX-002", "B", "EN_SERVICE", "EN_SERVICE");
        long id = idDe(envoyer("TN-SOU-001", "MODE_ECONOMIE", "{\"actif\":true}"));
        var client = new tn.tukhnanutha.commandes.mqtt.ClientMqttCommandes(
                new tn.tukhnanutha.commandes.mqtt.MqttProperties(true, "tcp://x:1883", "t", "porteurs/{code}/commandes",
                        "porteurs/+/commandes/ack", 1), service, json);
        byte[] accuseDeLaCommande = json.writeValueAsBytes(new AccuseCommande(id, "EXECUTEE", "usurpation", Instant.now()));

        // TN-SFX-002 (authentifié) tente d'accuser la commande de TN-SOU-001 : ignoré.
        client.traiter("porteurs/TN-SFX-002/commandes/ack", accuseDeLaCommande);
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("ENVOYEE"));

        // Topics mal formés : ignorés eux aussi.
        client.traiter("porteurs/TN-SOU-001/commandes/ack/extra", accuseDeLaCommande);
        client.traiter("autre/TN-SOU-001/commandes/ack", accuseDeLaCommande);
        client.traiter("porteurs//commandes/ack", accuseDeLaCommande);
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("ENVOYEE"));

        // Le bon Porteur, sur son propre topic, est accepté.
        client.traiter("porteurs/TN-SOU-001/commandes/ack", accuseDeLaCommande);
        mvc.perform(get("/api/commandes/" + id)).andExpect(jsonPath("$.statut").value("EXECUTEE"));
    }

    @Test
    void historiqueDUnPorteurDuPlusRecentAuPlusAncien() throws Exception {
        long premiere = idDe(envoyer("TN-SOU-001", "MODE_ECONOMIE", "{\"actif\":true}"));
        horloge.avancer(Duration.ofSeconds(5));
        envoyer("TN-SOU-004", "MODE_ECONOMIE", "{\"actif\":true}");
        horloge.avancer(Duration.ofSeconds(5));
        long troisieme = idDe(envoyer("TN-SOU-001", "CHANGER_CONTENU_ECRAN", "{\"contenuId\":\"promo-ete\"}"));

        mvc.perform(get("/api/commandes").param("porteur", "tn-sou-001"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(troisieme))
                .andExpect(jsonPath("$[1].id").value(premiere));
        mvc.perform(get("/api/commandes").param("limite", "1")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(troisieme));
        mvc.perform(get("/api/commandes")).andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get("/api/commandes/123456")).andExpect(status().isNotFound());
    }
}
