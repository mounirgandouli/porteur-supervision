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
import tn.tukhnanutha.interventions.InterventionsProperties;
import tn.tukhnanutha.interventions.depot.InterventionRepository;
import tn.tukhnanutha.interventions.domaine.Intervention;
import tn.tukhnanutha.interventions.domaine.Priorite;
import tn.tukhnanutha.interventions.domaine.StatutParc;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.service.RegistreParc;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.interventions.web.ConfigTestInterventions.jeton;

/** Support du planificateur de tournées : lecture d'un jour sans plafond, et « aujourd'hui » en heure de Tunis. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestInterventions.class)
class PlanificationJourTest {

    @Autowired MockMvc mvc;
    @Autowired InterventionRepository depot;
    @Autowired InterventionsProperties proprietes;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired Faux.Refs refs;
    @Autowired ObjectMapper json;

    @BeforeEach
    void preparer() {
        depot.deleteAll();
        registre.vider();
        refs.vider();
        horloge.regler(ConfigTestInterventions.DEPART);
        registre.enregistrer("TN-SOU-001", StatutParc.EN_SERVICE);
        refs.techniciens.add(new Referentiels.Technicien("id-t", "technicien", "Tarek Technicien"));
    }

    private static final String CORPS = """
            {"porteurCode":"TN-SOU-001","titre":"Visite","priorite":"NORMALE","datePrevue":"%s"}""";

    @Test
    void lefuseauParDefautEstAfricaTunis() {
        assertEquals(ZoneId.of("Africa/Tunis"), proprietes.fuseau());
    }

    @Test
    void aujourdhuiSeCalculeEnHeureDeTunisEtNonEnUtc() throws Exception {
        // 23 h 30 UTC le 30 octobre = 00 h 30 le 31 octobre à Tunis (UTC+1, sans heure d'été).
        horloge.regler(Instant.parse("2026-10-30T23:30:00Z"));
        mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content(CORPS.formatted("2026-10-31"))).andExpect(status().isCreated());
        mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content(CORPS.formatted("2026-10-30")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La date prévue ne peut pas être dans le passé"));
        // Une heure plus tôt (22 h 30 UTC = 23 h 30 à Tunis), le 30 est encore aujourd'hui.
        horloge.regler(Instant.parse("2026-10-30T22:30:00Z"));
        mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content(CORPS.formatted("2026-10-30"))).andExpect(status().isCreated());
    }

    @Test
    void lectureDUnJourSansLaFenetreDesCinqCentsPlusRecentes() throws Exception {
        Instant debut = Instant.parse("2026-10-01T08:00:00Z");
        // la plus ancienne (créée en premier) est prévue le 5 novembre ; 505 plus récentes sont prévues le 6
        depot.save(new Intervention("TN-SOU-001", "Ancienne", null, Priorite.NORMALE, LocalDate.parse("2026-11-05"),
                "operateur", debut));
        for (int i = 1; i <= 505; i++) {
            depot.save(new Intervention("TN-SOU-001", "Visite " + i, null, Priorite.NORMALE, LocalDate.parse("2026-11-06"),
                    "operateur", debut.plusSeconds(i)));
        }
        // sans filtre : la fenêtre des 500 plus récentes ne contient pas l'ancienne
        String sansFiltre = mvc.perform(get("/api/interventions").with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(500, json.readTree(sansFiltre).size());
        // avec la date : lue directement
        mvc.perform(get("/api/interventions").param("datePrevue", "2026-11-05").with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].titre").value("Ancienne"));
        // et les 505 du 6 novembre sont toutes là
        String jour6 = mvc.perform(get("/api/interventions").param("datePrevue", "2026-11-06").with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(505, json.readTree(jour6).size());
    }

    @Test
    void laLectureParDateRespecteLePerimetreEtRefuseUneDateInvalide() throws Exception {
        depot.save(new Intervention("TN-SOU-001", "Pour un technicien", null, Priorite.NORMALE, LocalDate.parse("2026-11-05"),
                "operateur", Instant.parse("2026-10-01T08:00:00Z")));
        // un technicien sans mission ne voit rien, même en demandant ce jour-là
        mvc.perform(get("/api/interventions").param("datePrevue", "2026-11-05").with(jeton("technicien", "TECHNICIEN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/interventions").param("datePrevue", "demain").with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isBadRequest());
    }
}
