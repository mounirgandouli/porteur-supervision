package tn.tukhnanutha.telemetrie.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.telemetrie.demo.AbonnePannesSimulees;
import tn.tukhnanutha.telemetrie.demo.DemoController;
import tn.tukhnanutha.telemetrie.demo.DemoService;
import tn.tukhnanutha.telemetrie.demo.EnvoiPannes;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.MesureRepository;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import tn.tukhnanutha.telemetrie.parc.EvenementParc;
import tn.tukhnanutha.telemetrie.parc.FichePorteur;
import tn.tukhnanutha.telemetrie.parc.TypeEvenementParc;
import tn.tukhnanutha.telemetrie.service.RegistreParcService;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import static org.hamcrest.Matchers.empty;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** demo.enabled=false : ni endpoint, ni abonné Kafka, ni envoi MQTT, ni stockage ni affichage des pannes simulées. */
@SpringBootTest(properties = "demo.enabled=false")
@AutoConfigureMockMvc
class DemoDesactiveTest {

    @Autowired ApplicationContext contexte;
    @Autowired MockMvc mvc;
    @Autowired TelemetrieService service;
    @Autowired RegistreParcService registre;
    @Autowired PorteurRepository porteurs;
    @Autowired MesureRepository mesures;
    @Autowired AlerteActiveRepository alertes;

    @Test
    void aucunComposantDeDemonstrationNEstCree() {
        assertEquals(0, contexte.getBeanNamesForType(DemoController.class).length);
        assertEquals(0, contexte.getBeanNamesForType(DemoService.class).length);
        assertEquals(0, contexte.getBeanNamesForType(AbonnePannesSimulees.class).length);
        assertTrue(contexte.getBeansOfType(EnvoiPannes.class).values().stream()
                .noneMatch(e -> e.getClass().getSimpleName().equals("EnvoiPannesMqtt")));
    }

    @Test
    void lesEndpointsDeDemonstrationNExistentPas() throws Exception {
        var admin = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        mvc.perform(post("/api/demo/pannes").with(admin).contentType("application/json")
                .content("{\"porteurCode\":\"X\",\"panne\":\"BATTERIE\"}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/demo/configuration").with(admin)).andExpect(status().isNotFound());
    }

    @Test
    void lesPannesSimuleesDuSimulateurNeSontNiStockeesNiMontrees() throws Exception {
        mesures.deleteAll();
        alertes.deleteAll();
        porteurs.deleteAll();
        var fiche = new FichePorteur("TN-OFF-001", TypePorteur.B, "Sousse", 35.8, 10.6, StatutParc.EN_SERVICE,
                LocalDate.now(), null);
        registre.appliquer(new EvenementParc(TypeEvenementParc.AJOUT, "TN-OFF-001", Instant.now(), "parc-service", null, fiche));
        service.enregistrer(new TelemetrieMessage("TN-OFF-001", "B", "Sousse", 35.8, 10.6, Instant.now(), "12:00", 80,
                300, 40, 150, 25, 70, true, 24, 55, 18, false, null, Set.of("BATTERIE")));

        assertTrue(porteurs.findById("TN-OFF-001").orElseThrow().getPannesSimulees().isEmpty(), "non stockées");
        mvc.perform(get("/api/porteurs/TN-OFF-001").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pannesSimulees", empty()));
    }
}
