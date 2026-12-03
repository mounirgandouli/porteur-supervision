package tn.tukhnanutha.interventions.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import tn.tukhnanutha.interventions.depot.EvenementEquipementRepository;
import tn.tukhnanutha.interventions.depot.InterventionRepository;
import tn.tukhnanutha.interventions.domaine.ActionEquipement;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.EvenementEquipement;
import tn.tukhnanutha.interventions.domaine.OperationRefuseeException;
import tn.tukhnanutha.interventions.domaine.StatutParc;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.service.InterventionService;
import tn.tukhnanutha.interventions.service.RegistreParc;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.interventions.web.ConfigTestInterventions.jeton;

/**
 * Inventaire et suivi des équipements : lecture et droits par rôle, DTO exposé, unicité garantie par la base,
 * y compris sous concurrence.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestInterventions.class)
class EquipementsApiTest {

    @Autowired MockMvc mvc;
    @Autowired InterventionRepository depot;
    @Autowired EvenementEquipementRepository journal;
    @Autowired InterventionService service;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired Faux.Refs refs;
    @Autowired ObjectMapper json;

    @BeforeEach
    void preparer() throws Exception {
        depot.deleteAll();
        journal.deleteAll();
        registre.vider();
        refs.vider();
        horloge.regler(ConfigTestInterventions.DEPART);
        registre.enregistrer("TN-SOU-001", StatutParc.EN_SERVICE);
        registre.enregistrer("TN-SFX-002", StatutParc.EN_SERVICE);
        registre.enregistrer("TN-OLD-003", StatutParc.RETIRE);
        refs.techniciens.add(new Referentiels.Technicien("id-t", "technicien", "Tarek Technicien"));
        refs.techniciens.add(new Referentiels.Technicien("id-a", "autre.tech", "Autre Technicien"));
        inventorier("TN-SOU-001", "ECRAN", "ECR-INIT", "SN-ECR-INIT");
        inventorier("TN-SOU-001", "RESEAU", "ROU-INIT", "SN-ROU-INIT");
        horloge.avancer(Duration.ofMinutes(1)); // les contrôles suivent l'inventaire
        // un contrôle réseau pour « technicien », un contrôle écran pour « autre.tech »
        controle("RESEAU", "technicien", "A_SURVEILLER");
        controle("ECRAN", "autre.tech", "A_SURVEILLER");
    }

    private ResultActions inventorier(String code, String domaine, String ref, String serie) throws Exception {
        return mvc.perform(post("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"porteurCode\":\"%s\",\"domaine\":\"%s\",\"reference\":\"%s\",\"numeroSerie\":\"%s\"}"
                        .formatted(code, domaine, ref, serie)));
    }

    private void controle(String domaine, String technicien, String resultat) throws Exception {
        String reponse = mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"porteurCode":"TN-SOU-001","titre":"Contrôle %s","priorite":"NORMALE","technicien":"%s",
                                 "datePrevue":"2026-10-30","nature":"PREVENTIVE","domainesControle":["%s"]}
                                """.formatted(domaine, technicien, domaine)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(reponse).get("id").asLong();
        mvc.perform(post("/api/interventions/" + id + "/demarrer").with(jeton(technicien, "TECHNICIEN")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/interventions/" + id + "/terminer").with(jeton(technicien, "TECHNICIEN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rapport\":\"Contrôle effectué sur site\",\"resultatsControle\":{\"%s\":\"%s\"}}"
                                .formatted(domaine, resultat)))
                .andExpect(status().isOk());
        horloge.avancer(Duration.ofMinutes(1));
    }

    private List<String> domaines(JwtRequestPostProcessor jeton) throws Exception {
        String corps = mvc.perform(get("/api/interventions/equipements").with(jeton))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> resultat = new ArrayList<>();
        json.readTree(corps).forEach(n -> resultat.add(n.get("domaine").asText()));
        return resultat.stream().sorted().toList();
    }

    private long creerEtDemarrer(String code, String domaine, String technicien) throws Exception {
        String reponse = mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"porteurCode":"%s","titre":"Contrôle %s","priorite":"NORMALE","technicien":"%s",
                                 "datePrevue":"2026-10-30","nature":"PREVENTIVE","domainesControle":["%s"]}
                                """.formatted(code, domaine, technicien, domaine)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(reponse).get("id").asLong();
        mvc.perform(post("/api/interventions/" + id + "/demarrer").with(jeton(technicien, "TECHNICIEN"))).andExpect(status().isOk());
        return id;
    }

    private void terminer(long id, String technicien, String domaine, String resultat) throws Exception {
        mvc.perform(post("/api/interventions/" + id + "/terminer").with(jeton(technicien, "TECHNICIEN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rapport\":\"Contrôle effectué sur site\",\"resultatsControle\":{\"%s\":\"%s\"}}".formatted(domaine, resultat)))
                .andExpect(status().isOk());
        horloge.avancer(Duration.ofMinutes(1));
    }

    private JsonNode ligne(String code, String domaine) throws Exception {
        String corps = mvc.perform(get("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        for (JsonNode n : json.readTree(corps)) {
            if (n.get("porteurCode").asText().equals(code) && n.get("domaine").asText().equals(domaine)) return n;
        }
        return null;
    }

    /**
     * Recette manuelle : équipement Écran inventorié, deux contrôles « réparation nécessaire » terminés ensuite, une
     * intervention Écran en cours sur le même domaine, et une réparation relevée sur un domaine jamais inventorié.
     */
    @Test
    void deuxReparationsApresLInventaireAvecUneInterventionEnCoursLigneEtRecommandationPresentes() throws Exception {
        inventorier("TN-SFX-002", "ECRAN", "ECR-INIT", "SN-ECR-INIT").andExpect(status().isCreated());
        horloge.avancer(Duration.ofMinutes(1));
        long a = creerEtDemarrer("TN-SFX-002", "ECRAN", "technicien");
        long b = creerEtDemarrer("TN-SFX-002", "ECRAN", "autre.tech");
        long enCours = creerEtDemarrer("TN-SFX-002", "ECRAN", "technicien");     // reste EN_COURS
        terminer(b, "autre.tech", "ECRAN", "REPARATION_NECESSAIRE");
        terminer(a, "technicien", "ECRAN", "REPARATION_NECESSAIRE");
        long energie = creerEtDemarrer("TN-SFX-002", "ENERGIE", "technicien");
        terminer(energie, "technicien", "ENERGIE", "REPARATION_NECESSAIRE");     // domaine jamais inventorié

        JsonNode ecran = ligne("TN-SFX-002", "ECRAN");
        assertNotNull(ecran, "la ligne Écran doit exister");
        assertEquals(2, ecran.get("reparationsNecessaires").asInt());
        assertTrue(ecran.get("remplacementRecommande").asBoolean());
        assertEquals("A_TRAITER", ecran.get("etatSuivi").asText());
        assertTrue(ecran.get("inventorie").asBoolean());
        assertEquals("ECR-INIT", ecran.get("referenceInstallee").asText());
        assertEquals("EN_COURS", depot.findById(enCours).orElseThrow().getStatut().name(), "l'intervention en cours ne bloque rien");

        JsonNode nonInventorie = ligne("TN-SFX-002", "ENERGIE");
        assertNotNull(nonInventorie, "les réparations sans équipement inventorié ne sont pas ignorées");
        assertFalse(nonInventorie.get("inventorie").asBoolean());
        assertEquals(1, nonInventorie.get("reparationsNecessaires").asInt());
        assertTrue(nonInventorie.get("recommandation").asText().startsWith("Équipement non inventorié"));
        assertTrue(nonInventorie.get("referenceInstallee").isNull());
    }

    @Test
    void sansJeton401EnLectureEtEnEcriture() throws Exception {
        mvc.perform(get("/api/interventions/equipements")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/interventions/equipements").contentType(MediaType.APPLICATION_JSON)
                .content("{\"porteurCode\":\"TN-SOU-001\",\"domaine\":\"METEO\",\"reference\":\"R\",\"numeroSerie\":\"S\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminOperateurEtDirectionVoientTousLesEquipements() throws Exception {
        for (String role : new String[]{"ADMIN", "OPERATEUR", "DIRECTION"}) {
            assertEquals(List.of("ECRAN", "RESEAU"), domaines(jeton(role.toLowerCase(), role)), role);
        }
    }

    @Test
    void leTechnicienNeVoitQueLesEquipementsDeSesControles() throws Exception {
        assertEquals(List.of("RESEAU"), domaines(jeton("technicien", "TECHNICIEN")));
        assertEquals(List.of("ECRAN"), domaines(jeton("autre.tech", "TECHNICIEN")));
        assertEquals(List.of(), domaines(jeton("sans.mission", "TECHNICIEN")));
    }

    @Test
    void leResponsableDeFilialeNeVoitQueLesDomainesDeSaFiliale() throws Exception {
        assertEquals(List.of("ECRAN"), domaines(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")));
        assertEquals(List.of("RESEAU"), domaines(jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK")));
        assertEquals(List.of(), domaines(jeton("resp.axgen", "RESPONSABLE_FILIALE", "AXGEN")));
        assertEquals(List.of("ECRAN", "RESEAU"), domaines(jeton("resp.tpot", "RESPONSABLE_FILIALE", "TPOT")));
        assertEquals(List.of(), domaines(jeton("resp.inconnu", "RESPONSABLE_FILIALE", "INCONNUE")));
        assertEquals(List.of(), domaines(jeton("resp.sans", "RESPONSABLE_FILIALE")));
    }

    @Test
    void leCompteDuSimulateurNaAucunAccesALInventaire() throws Exception {
        mvc.perform(get("/api/interventions/equipements").with(jeton("simulateur", "SIMULATEUR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void seulsAdminEtOperateurInventorient() throws Exception {
        String corps = "{\"porteurCode\":\"TN-SFX-002\",\"domaine\":\"METEO\",\"reference\":\"MET-1\",\"numeroSerie\":\"SN-MET-1\"}";
        for (String role : new String[]{"TECHNICIEN", "RESPONSABLE_FILIALE", "DIRECTION", "SIMULATEUR"}) {
            mvc.perform(post("/api/interventions/equipements").with(jeton(role.toLowerCase(), role, "TPOT"))
                    .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/interventions/equipements").with(jeton("admin", "ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isCreated());
        assertEquals(0, journal.findByPorteurCodeOrderByDateEvenementDescIdDesc("TN-SFX-002").stream()
                .filter(e -> e.getDomaine() == DomaineControle.ECRAN).count());
    }

    @Test
    void laReponseDeLInventaireEstUnDtoEtNonLEntiteJpa() throws Exception {
        String corps = inventorier("TN-SFX-002", "ENERGIE", "BAT-1", "SN-BAT-1").andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.porteurCode").value("TN-SFX-002"))
                .andExpect(jsonPath("$.domaine").value("ENERGIE"))
                .andExpect(jsonPath("$.action").value("INSTALLATION_INITIALE"))
                .andExpect(jsonPath("$.reference").value("BAT-1"))
                .andExpect(jsonPath("$.numeroSerie").value("SN-BAT-1"))
                .andExpect(jsonPath("$.acteur").value("operateur"))
                .andReturn().getResponse().getContentAsString();
        JsonNode n = json.readTree(corps);
        assertFalse(n.has("installationInitiale"), "colonne technique d'unicité jamais exposée");
        assertEquals(11, n.size(), "champs du DTO uniquement : " + corps);
    }

    @Test
    void lInventaireRefuseLesDonneesInvalidesLesPorteursInconnusOuRetires() throws Exception {
        mvc.perform(post("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"porteurCode\":\"TN-SFX-002\",\"domaine\":\"ENERGIE\",\"reference\":\"\",\"numeroSerie\":\"S\"}"))
                .andExpect(status().isBadRequest());
        inventorier("TN-INCONNU-9", "ENERGIE", "R", "S").andExpect(status().isConflict());
        inventorier("TN-OLD-003", "ENERGIE", "R", "S").andExpect(status().isConflict());
        inventorier("TN-SOU-001", "ECRAN", "AUTRE", "AUTRE").andExpect(status().isConflict());
    }

    @Test
    void lUniciteDeLInstallationInitialeEstGarantieParLaBaseMemeSansPasserParLeService() {
        assertThrows(DataIntegrityViolationException.class, () -> journal.saveAndFlush(new EvenementEquipement(
                "TN-SOU-001", DomaineControle.ECRAN, ActionEquipement.INSTALLATION_INITIALE, "X", "Y", null, null,
                Instant.now(), null, "intrus")));
        // les remplacements, eux, sont illimités
        for (int i = 0; i < 3; i++) {
            journal.saveAndFlush(new EvenementEquipement("TN-SOU-001", DomaineControle.ECRAN, ActionEquipement.REMPLACEMENT,
                    "R" + i, "S" + i, null, null, Instant.now(), (long) i, "technicien"));
        }
        assertEquals(4, journal.findByPorteurCodeOrderByDateEvenementDescIdDesc("TN-SOU-001").stream()
                .filter(e -> e.getDomaine() == DomaineControle.ECRAN).count());
    }

    @Test
    void huitDemandesSimultaneesPourLeMemeEquipementNenCreentQuUne() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Boolean>> taches = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int n = i;
                taches.add(() -> {
                    try {
                        service.installerEquipement("TN-SFX-002", DomaineControle.METEO, "MET-" + n, "SN-" + n, "operateur", "jeton");
                        return true;
                    } catch (OperationRefuseeException e) {
                        return false;
                    }
                });
            }
            int reussites = 0;
            for (Future<Boolean> f : pool.invokeAll(taches)) {
                if (f.get()) reussites++;
            }
            assertEquals(1, reussites, "une seule installation initiale par équipement");
            assertEquals(1, journal.findByPorteurCodeOrderByDateEvenementDescIdDesc("TN-SFX-002").size());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void lesRecommandationsContiennentLeNumeroDInterventionComplet() throws Exception {
        controle("RESEAU", "technicien", "REPARATION_NECESSAIRE");
        controle("RESEAU", "technicien", "A_SURVEILLER");
        String reponse = mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"porteurCode":"TN-SOU-001","titre":"Remplacer le réseau","priorite":"HAUTE",
                                 "technicien":"technicien","datePrevue":"2026-10-30","nature":"PREVENTIVE",
                                 "domainesControle":["RESEAU"],"remplacementPlanifie":true}"""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(reponse).get("id").asLong();
        String liste = mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode reseau = StreamSupport.stream(json.readTree(liste).spliterator(), false)
                .filter(n -> "RESEAU".equals(n.get("domaine").asText())).findFirst().orElseThrow();
        assertEquals("PLANIFIEE", reseau.get("etatSuivi").asText());
        assertEquals("Remplacement planifié (intervention n° " + id + ").", reseau.get("recommandation").asText());
    }
}
