package tn.tukhnanutha.alertes.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.Alerte;
import tn.tukhnanutha.alertes.domaine.RegleAlerte;
import tn.tukhnanutha.alertes.domaine.Severite;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.kafka.MesureRecue;
import tn.tukhnanutha.alertes.service.AlerteService;
import tn.tukhnanutha.alertes.service.InitialisationRegles;
import tn.tukhnanutha.alertes.service.RegistreParc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({ConfigTestAlertes.class, ConfigJetonAdmin.class})
class RegleControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AlerteService service;
    @Autowired AlerteRepository alertes;
    @Autowired RegleAlerteRepository regles;
    @Autowired InitialisationRegles initialisation;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;

    private Long batterieFaible;

    @BeforeEach
    void repartirDeZero() {
        alertes.deleteAll();
        regles.deleteAll();
        initialisation.installerSiVide();
        registre.vider();
        horloge.regler(ConfigTestAlertes.DEPART);
        batterieFaible = regles.findAllByOrderByIdAsc().stream()
                .filter(r -> r.getNom().equals("Batterie faible")).findFirst().map(RegleAlerte::getId).orElseThrow();
    }

    private void mesureBatterie(String code, double batterie) {
        service.traiterMesure(new MesureRecue(code, "B", horloge.instant(), horloge.instant(),
                batterie, 150, 10, 60, true, 24));
    }

    private String corps(String nom, String metrique, String operateur, double seuil, String severite, boolean active) {
        return """
                {"nom": "%s", "metrique": "%s", "operateur": "%s", "seuil": %s, "severite": "%s", "active": %s}"""
                .formatted(nom, metrique, operateur, seuil, severite, active);
    }

    @Test
    void creerUneRegleEtLAppliquerDesLaMesureSuivante() throws Exception {
        mvc.perform(post("/api/regles").contentType(MediaType.APPLICATION_JSON)
                        .content(corps("Surchauffe", "TEMPERATURE_C", "SUPERIEUR", 45, "MAJEURE", true)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/regles/")))
                .andExpect(jsonPath("$.condition").value("> 45 °C"));

        service.traiterMesure(new MesureRecue("TN-SFX-001", "C", horloge.instant(), horloge.instant(),
                80, 150, 10, 60, true, 51.5));
        assertEquals("Surchauffe : 51,5 °C (seuil > 45 °C)", alertes.findAll().get(0).getMessage());
    }

    @Test
    void uneRegleInvalideEstRefusee() throws Exception {
        mvc.perform(post("/api/regles").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\": \"\", \"metrique\": \"BATTERIE_PCT\", \"operateur\": \"INFERIEUR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("le nom est obligatoire")))
                .andExpect(jsonPath("$.detail", containsString("le seuil est obligatoire")));
        mvc.perform(post("/api/regles").contentType(MediaType.APPLICATION_JSON)
                        .content(corps("X", "INCONNUE", "INFERIEUR", 1, "MAJEURE", true)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unNouveauSeuilSAppliqueALaMesureSuivante() throws Exception {
        mvc.perform(put("/api/regles/{id}", batterieFaible).contentType(MediaType.APPLICATION_JSON)
                        .content(corps("Batterie faible", "BATTERIE_PCT", "INFERIEUR", 30, "MAJEURE", true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seuil").value(30.0))
                .andExpect(jsonPath("$.condition").value("< 30 %"));

        mesureBatterie("TN-SFX-002", 25);
        assertEquals(1, alertes.count());
    }

    @Test
    void desactiverUneRegleResoutSesAlertesEtNeDeclencheplus() throws Exception {
        mesureBatterie("TN-SFX-003", 15);
        mvc.perform(put("/api/regles/{id}", batterieFaible).contentType(MediaType.APPLICATION_JSON)
                        .content(corps("Batterie faible", "BATTERIE_PCT", "INFERIEUR", 20, "MAJEURE", false)))
                .andExpect(jsonPath("$.active").value(false));

        Alerte alerte = alertes.findAll().get(0);
        assertEquals(StatutAlerte.RESOLUE, alerte.getStatut());
        assertEquals("Règle désactivée", alerte.getCommentaireResolution());

        mesureBatterie("TN-SFX-003", 14);
        assertEquals(1, alertes.count());
    }

    @Test
    void changerLaSeveriteMetAJourLesAlertesActives() throws Exception {
        mesureBatterie("TN-SFX-004", 15);
        mvc.perform(put("/api/regles/{id}", batterieFaible).contentType(MediaType.APPLICATION_JSON)
                .content(corps("Batterie faible", "BATTERIE_PCT", "INFERIEUR", 20, "CRITIQUE", true)));
        assertEquals(Severite.CRITIQUE, alertes.findAll().get(0).getSeverite());
    }

    @Test
    void supprimerUneRegleGardeLHistorique() throws Exception {
        mesureBatterie("TN-SFX-005", 15);
        mvc.perform(delete("/api/regles/{id}", batterieFaible)).andExpect(status().isNoContent());

        mvc.perform(get("/api/regles")).andExpect(jsonPath("$", hasSize(4)));
        Alerte alerte = alertes.findAll().get(0);
        assertEquals(StatutAlerte.RESOLUE, alerte.getStatut());
        assertEquals("Batterie faible", alerte.getRegleNom());
        mvc.perform(get("/api/regles/{id}", batterieFaible)).andExpect(status().isNotFound());
    }
}
