package tn.tukhnanutha.parc.web;

import tn.tukhnanutha.parc.mqtt.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.parc.depot.PorteurRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Réconciliation par écarts, compte immédiat, rotation de clé, resynchronisation : broker simulé en mémoire. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ParcControllerTest.ConfigTest.class)
class ReconciliationMqttTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AdministrationMqttMemoire broker;
    @Autowired PorteurRepository porteurs;
    @Autowired IdentifiantsMqttRepository identifiants;
    @Autowired ProvisionnementMqtt provisionnement;
    @Autowired org.springframework.transaction.support.TransactionTemplate transactions;
    ReconciliationMqtt reconciliation;

    @BeforeEach void preparer() {
        broker.indisponible = false;
        reconciliation = new ReconciliationMqtt(porteurs, identifiants, provisionnement, broker);
    }

    private String creerPorteur() throws Exception {
        String code = "TN-REC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        mvc.perform(post("/api/parc/porteurs").contentType(MediaType.APPLICATION_JSON).content("""
            {"code":"%s","type":"C","ville":"Sousse","latitude":35.8,"longitude":10.6,
            "dateMiseEnServicePrevue":"2026-11-15"}""".formatted(code))).andExpect(status().isCreated());
        return code;
    }

    @Test void unPorteurCreeADejaSonCompteSansAttendreLeTour() throws Exception {
        String code = creerPorteur();
        assertTrue(broker.clients.containsKey(code), "Le compte est créé juste après le commit");
        assertTrue(provisionnement.compteConnu(code));
    }

    @Test void unTourSansEcartNeSollicitePasLeBroker() throws Exception {
        creerPorteur();
        reconciliation.passeComplete();
        broker.appels.clear();
        var bilan = reconciliation.traiterEcarts();
        assertEquals(0, bilan.assures());
        assertEquals(0, bilan.revoques());
        assertTrue(broker.appels.isEmpty(), "Aucun appel au broker quand rien n'a changé : " + broker.appels);
    }

    @Test void unCompteManquantEstRecreeAuTourSuivantEtSeulCeCompte() throws Exception {
        String code = creerPorteur();
        reconciliation.passeComplete();
        provisionnement.revoquerCompte(code); // le compte disparaît du broker et de la mémoire
        broker.appels.clear();
        reconciliation.traiterEcarts();
        assertTrue(broker.clients.containsKey(code));
        assertEquals(1, broker.appels.size(), "Un seul appel : " + broker.appels);
        assertEquals("assurer " + code, broker.appels.get(0));
    }

    @Test void unRetraitEstRevoqueAuTourSuivant() throws Exception {
        String code = creerPorteur();
        reconciliation.passeComplete();
        // Retrait fait en base seulement (le broker n'a pas pu être joint pendant la requête).
        var porteur = porteurs.findById(code).orElseThrow();
        porteur.retirer("Fin de série", Instant.now());
        porteurs.save(porteur);
        var bilan = reconciliation.traiterEcarts();
        assertEquals(1, bilan.revoques());
        assertFalse(broker.clients.containsKey(code));
    }

    @Test void leTourCompletRevoqueLesComptesDesPorteursRetiresEtResynchroniseLesRoles() throws Exception {
        String code = creerPorteur();
        var porteur = porteurs.findById(code).orElseThrow();
        porteur.retirer("Fin de série", Instant.now());
        porteurs.save(porteur);
        broker.clients.put(code, "ancien"); // un compte oublié sur le broker
        int avant = broker.resynchronisations;
        var bilan = reconciliation.passeComplete();
        assertTrue(bilan.complet());
        assertFalse(broker.clients.containsKey(code));
        assertEquals(avant + 1, broker.resynchronisations);
    }

    @Test void unTourCompletNeCoupePasLesComptesDejaAlignesSaufDemandeForcee() throws Exception {
        String code = creerPorteur();
        reconciliation.passeComplete();
        assertTrue(identifiants.codesAlignes().contains(code), "le compte est marqué aligné après sa création");
        broker.appels.clear();
        reconciliation.passeComplete();
        assertFalse(broker.appels.contains("assurer " + code),
            "Un compte aligné n'est pas réécrit (le broker couperait la session du Porteur) : " + broker.appels);
        broker.appels.clear();
        reconciliation.passeComplete(true);
        assertTrue(broker.appels.contains("assurer " + code), "forcer = réaligne tous les mots de passe");
    }

    @Test void unCompteAbsentDuBrokerEstRecreeMemeSiLaBaseLeDitAligne() throws Exception {
        String code = creerPorteur();
        reconciliation.passeComplete();
        broker.clients.remove(code); // volume du broker effacé
        reconciliation.passeComplete();
        assertTrue(broker.clients.containsKey(code));
    }

    @Test void unBrokerIndisponibleInterrompUnTourSansPerdreLEtat() throws Exception {
        String code = creerPorteur();
        reconciliation.passeComplete();
        provisionnement.revoquerCompte(code);
        broker.indisponible = true;
        reconciliation.synchroniser(); // ne lève rien
        assertFalse(provisionnement.compteConnu(code));
        broker.indisponible = false;
        reconciliation.traiterEcarts();
        assertTrue(broker.clients.containsKey(code));
    }

    @Test void rotationDeCleLesSecretsSontRechiffresEtResteLisibles() {
        String code = "TN-ROT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String cle1 = Base64.getEncoder().encodeToString(new byte[32]);
        byte[] octets2 = new byte[32];
        Arrays.fill(octets2, (byte) 7);
        String cle2 = Base64.getEncoder().encodeToString(octets2);
        // Tout se passe dans une transaction annulée : la rotation touche toutes les lignes, donc pas de résidu.
        transactions.executeWithoutResult(t -> {
            CoffreMqtt ancien = new CoffreMqtt(cle1, "1", "");
            String secret = ancien.generer();
            String chiffreAncien = ancien.chiffrer(code, secret);
            assertTrue(chiffreAncien.startsWith("v1."));
            identifiants.save(new IdentifiantMqtt(code, chiffreAncien));

            CoffreMqtt nouveau = new CoffreMqtt(cle2, "2", "1:" + cle1);
            assertEquals(secret, nouveau.dechiffrer(code, chiffreAncien), "L'ancienne clé reste lisible");
            assertFalse(nouveau.estAJour(chiffreAncien));
            var rotation = new ProvisionnementMqtt(identifiants, nouveau, broker, porteurs);
            assertTrue(rotation.rechiffrerTout() >= 1);
            String chiffreNouveau = identifiants.findById(code).orElseThrow().getSecretChiffre();
            assertTrue(chiffreNouveau.startsWith("v2."));
            assertEquals(secret, nouveau.dechiffrer(code, chiffreNouveau));
            assertThrows(IllegalStateException.class, () -> new CoffreMqtt(cle2, "2", "").dechiffrer(code, chiffreAncien),
                "Sans l'ancienne clé, le secret v1 est illisible");
            assertEquals(0, rotation.rechiffrerTout(), "Idempotent : plus rien à rechiffrer");
            t.setRollbackOnly();
        });
    }

    @Test void leFormatHeriteSansVersionEstLuAvecLaCleDeVersionUn() {
        String code = "TN-OLD-1";
        CoffreMqtt ancien = new CoffreMqtt(Base64.getEncoder().encodeToString(new byte[32]), "1", "");
        String secret = ancien.generer();
        String sansVersion = ancien.chiffrer(code, secret).substring(3); // « v1. » retiré = ancien format
        assertEquals("1", ancien.versionDe(sansVersion));
        assertEquals(secret, ancien.dechiffrer(code, sansVersion));
    }

    @Test void uneCleAbsenteDonneUnMessageClair() {
        var e = assertThrows(IllegalStateException.class, () -> new CoffreMqtt("", "1", ""));
        assertTrue(e.getMessage().contains("MQTT_CLE_CHIFFREMENT") && e.getMessage().contains("generer-secrets"));
    }

    @Test void lEndpointDeResynchronisationEstReserveAAdmin() throws Exception {
        for (String role : new String[]{"OPERATEUR", "DIRECTION", "TECHNICIEN", "RESPONSABLE_FILIALE"}) {
            mvc.perform(post("/api/parc/mqtt/resynchronisation")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))))
                .andExpect(status().isForbidden());
        }
        // Provisionnement désactivé dans ce contexte de test : réponse explicite, jamais 500.
        mvc.perform(post("/api/parc/mqtt/resynchronisation")).andExpect(status().isConflict());
    }

    @Test void lesRolesDuServiceSontIdentiquesAuFichierDuBroker() throws Exception {
        Path infra = Path.of("..", "..", "infra", "mosquitto", "roles.json");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(infra), "infra/ absent du contexte de build");
        try (var in = getClass().getResourceAsStream("/mqtt/roles.json")) {
            assertEquals(json.readTree(Files.readString(infra)), json.readTree(in),
                "Même définition des rôles pour l'initialisation hors ligne et la resynchronisation");
        }
    }
}
