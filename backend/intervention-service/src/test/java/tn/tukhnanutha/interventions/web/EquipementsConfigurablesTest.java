package tn.tukhnanutha.interventions.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.interventions.InterventionsProperties;
import tn.tukhnanutha.interventions.depot.EvenementEquipementRepository;
import tn.tukhnanutha.interventions.depot.InterventionRepository;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.StatutParc;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.service.RegistreParc;

import java.time.Duration;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.interventions.web.ConfigTestInterventions.jeton;

/** Domaines suivis et seuils viennent de application.yml, plus du code. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestInterventions.class)
@TestPropertySource(properties = {
        "interventions.equipements.seuil-signalements=2",
        "interventions.equipements.seuil-reparations=7",
        "interventions.equipements.domaines=ENERGIE,RESEAU,ECRAN"})
class EquipementsConfigurablesTest {

    @Autowired MockMvc mvc;
    @Autowired InterventionsProperties proprietes;
    @Autowired InterventionRepository depot;
    @Autowired EvenementEquipementRepository journal;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired Faux.Refs refs;
    @Autowired ObjectMapper json;

    @BeforeEach
    void preparer() {
        depot.deleteAll();
        journal.deleteAll();
        registre.vider();
        refs.vider();
        horloge.regler(ConfigTestInterventions.DEPART);
        registre.enregistrer("TN-SOU-001", StatutParc.EN_SERVICE);
        refs.techniciens.add(new Referentiels.Technicien("id-t", "technicien", "Tarek Technicien"));
    }

    @Test
    void laConfigurationEstLueDepuisLesPropriete() {
        assertEquals(2, proprietes.equipements().seuilSignalements());
        assertEquals(7, proprietes.equipements().seuilReparations());
        assertEquals(Set.of(DomaineControle.ENERGIE, DomaineControle.RESEAU, DomaineControle.ECRAN),
                proprietes.equipements().domaines());
    }

    @Test
    void leSeuilConfigureDeclencheLaRecommandationAvecDeuxSignalements() throws Exception {
        for (int i = 0; i < 2; i++) {
            String reponse = mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"porteurCode":"TN-SOU-001","titre":"Contrôle","priorite":"NORMALE","technicien":"technicien",
                                     "datePrevue":"2026-10-30","nature":"PREVENTIVE","domainesControle":["ECRAN"]}"""))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            long id = json.readTree(reponse).get("id").asLong();
            mvc.perform(post("/api/interventions/" + id + "/demarrer").with(jeton("technicien", "TECHNICIEN")))
                    .andExpect(status().isOk());
            mvc.perform(post("/api/interventions/" + id + "/terminer").with(jeton("technicien", "TECHNICIEN"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"rapport\":\"Contrôle effectué sur site\",\"resultatsControle\":{\"ECRAN\":\"A_SURVEILLER\"}}"))
                    .andExpect(status().isOk());
            horloge.avancer(Duration.ofMinutes(1));
        }
        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].signalements").value(2))
                .andExpect(jsonPath("$[0].remplacementRecommande").value(true))
                .andExpect(jsonPath("$[0].recommandation", containsString("2 signalements ou 7 réparations")));
    }

    @Test
    void unDomaineHorsConfigurationEstRefuseALInventaireEtAuxControles() throws Exception {
        mvc.perform(post("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"porteurCode\":\"TN-SOU-001\",\"domaine\":\"METEO\",\"reference\":\"R\",\"numeroSerie\":\"S\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("METEO")));
        mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"porteurCode":"TN-SOU-001","titre":"Contrôle météo","priorite":"NORMALE",
                                 "datePrevue":"2026-10-30","nature":"PREVENTIVE","domainesControle":["METEO"]}"""))
                .andExpect(status().isConflict());
        assertTrue(journal.findAll().isEmpty());
    }
}
