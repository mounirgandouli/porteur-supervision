package tn.tukhnanutha.interventions.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.interventions.depot.InterventionRepository;
import tn.tukhnanutha.interventions.domaine.StatutParc;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.service.RegistreParc;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.interventions.web.ConfigTestInterventions.jeton;

/**
 * Droits par rôle : ADMIN et OPERATEUR créent, assignent et annulent ; le TECHNICIEN démarre et termine les siennes ;
 * DIRECTION voit tout ; un RESPONSABLE_FILIALE ne voit que les interventions liées aux alertes de sa filiale.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestInterventions.class)
class SecuriteInterventionsTest {

    @Autowired MockMvc mvc;
    @Autowired InterventionRepository depot;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired Faux.Refs refs;
    @Autowired ObjectMapper json;

    private long batterie;
    private long ecran;
    private long sansAlerte;

    @BeforeEach
    void preparer() throws Exception {
        depot.deleteAll();
        registre.vider();
        refs.vider();
        horloge.regler(ConfigTestInterventions.DEPART);
        registre.enregistrer("TN-SOU-001", StatutParc.EN_SERVICE);
        refs.techniciens.add(new Referentiels.Technicien("id-t", "technicien", "Tarek Technicien"));
        refs.alertes.put(1L, new Referentiels.AlerteLiee(1L, "TN-SOU-001", "BATTERIE_PCT", "Batterie faible", "OUVERTE"));
        refs.alertes.put(2L, new Referentiels.AlerteLiee(2L, "TN-SOU-001", "ECRAN_ACTIF", "Écran éteint", "OUVERTE"));
        batterie = creer("1", "\"technicien\"");
        ecran = creer("2", "null");
        sansAlerte = creer("null", "null");
    }

    private long creer(String alerteId, String technicien) throws Exception {
        String corps = """
                {"porteurCode": "TN-SOU-001", "alerteId": %s, "titre": "T", "priorite": "NORMALE", "technicien": %s,
                 "datePrevue": "2026-10-30"}""".formatted(alerteId, technicien);
        String reponse = mvc.perform(post("/api/interventions").with(jeton("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(reponse).get("id").asLong();
    }

    private static final String CREATION = """
            {"porteurCode": "TN-SOU-001", "titre": "T", "priorite": "NORMALE", "datePrevue": "2026-10-30"}""";

    @Test
    void sansJeton401() throws Exception {
        mvc.perform(get("/api/interventions")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/interventions").contentType(MediaType.APPLICATION_JSON).content(CREATION))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void seulsAdminEtOperateurCreentAssignentEtAnnulent() throws Exception {
        for (String r : new String[]{"TECHNICIEN", "RESPONSABLE_FILIALE", "DIRECTION", "SIMULATEUR"}) {
            var j = jeton(r.toLowerCase(), r, "AXGEN");
            mvc.perform(post("/api/interventions").with(j).contentType(MediaType.APPLICATION_JSON).content(CREATION))
                    .andExpect(status().isForbidden());
            mvc.perform(put("/api/interventions/" + ecran + "/technicien").with(j)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"technicien\": \"technicien\"}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/interventions/" + ecran + "/annuler").with(j)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content(CREATION)).andExpect(status().isCreated());
    }

    @Test
    void seulLeTechnicienDemarreEtTermine() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR", "DIRECTION", "RESPONSABLE_FILIALE"}) {
            mvc.perform(post("/api/interventions/" + batterie + "/demarrer").with(jeton(r.toLowerCase(), r, "AXGEN")))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/interventions/" + batterie + "/demarrer").with(jeton("technicien", "TECHNICIEN")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/interventions/" + batterie + "/terminer").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"rapport\": \"Rapport assez long\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void visibiliteParRole() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR", "DIRECTION"}) {
            mvc.perform(get("/api/interventions").with(jeton(r.toLowerCase(), r))).andExpect(jsonPath("$", hasSize(3)));
        }
        mvc.perform(get("/api/interventions").with(jeton("technicien", "TECHNICIEN")))
                .andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].id").value(batterie));

        // batterie → SPH_AIR et AXGEN ; écran → TPUB ; sans alerte : aucune filiale
        mvc.perform(get("/api/interventions").with(jeton("resp.axgen", "RESPONSABLE_FILIALE", "AXGEN")))
                .andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].id").value(batterie));
        mvc.perform(get("/api/interventions").with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].id").value(ecran));
        mvc.perform(get("/api/interventions").with(jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK")))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/interventions").with(jeton("resp.sans", "RESPONSABLE_FILIALE")))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/interventions/" + batterie).with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/interventions/" + sansAlerte).with(jeton("direction", "DIRECTION"))).andExpect(status().isOk());
        mvc.perform(get("/api/interventions").with(jeton("simu", "SIMULATEUR"))).andExpect(status().isForbidden());
    }

    @Test
    void pasDeSuppression() throws Exception {
        mvc.perform(delete("/api/interventions/" + batterie).with(jeton("admin", "ADMIN"))).andExpect(status().isForbidden());
    }
}
