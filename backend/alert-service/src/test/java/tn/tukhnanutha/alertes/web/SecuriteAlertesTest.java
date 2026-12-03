package tn.tukhnanutha.alertes.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.Alerte;
import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.kafka.MesureRecue;
import tn.tukhnanutha.alertes.service.AlerteService;
import tn.tukhnanutha.alertes.service.InitialisationRegles;
import tn.tukhnanutha.alertes.service.RegistreParc;

import java.util.List;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Droits par rôle sur les alertes et les règles, et filtrage des alertes par filiale. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestAlertes.class)
class SecuriteAlertesTest {

    private static final String[] TOUS = {"ADMIN", "OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"};

    @Autowired MockMvc mvc;
    @Autowired AlerteService service;
    @Autowired AlerteRepository alertes;
    @Autowired RegleAlerteRepository regles;
    @Autowired InitialisationRegles initialisation;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;

    @BeforeEach
    void preparer() {
        alertes.deleteAll();
        regles.deleteAll();
        initialisation.installerSiVide();
        registre.vider();
        horloge.regler(ConfigTestAlertes.DEPART);
        // une alerte par filiale : batterie (SPH_AIR/AXGEN), écran (TPUB), débit (AEROLINK)
        service.traiterMesure(new MesureRecue("TN-SEC-001", "B", horloge.instant(), horloge.instant(), 15, 150, 10, 60, true, 24));
        service.traiterMesure(new MesureRecue("TN-SEC-002", "A", horloge.instant(), horloge.instant(), 80, 150, 10, 60, false, 24));
        service.traiterMesure(new MesureRecue("TN-SEC-003", "C", horloge.instant(), horloge.instant(), 80, 150, 10, 3, true, 24));
    }

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static JwtRequestPostProcessor responsable(String filiale) {
        return jwt().jwt(j -> {
            if (filiale != null) {
                j.claim("filiale", filiale);
            }
        }).authorities(new SimpleGrantedAuthority("ROLE_RESPONSABLE_FILIALE"));
    }

    private Long idDeLAlerte(Metrique metrique) {
        return alertes.findAll().stream().filter(a -> a.getMetrique() == metrique).map(Alerte::getId).findFirst().orElseThrow();
    }

    @Test
    void sansJetonToutEstRefuse() throws Exception {
        mvc.perform(get("/api/alertes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/regles")).andExpect(status().isUnauthorized());
        mvc.perform(get("/ws")).andExpect(status().isUnauthorized());
    }

    @Test
    void lesProfilsGlobauxVoientToutesLesAlertes() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR", "DIRECTION"}) {
            mvc.perform(get("/api/alertes").with(role(r))).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(3)));
        }
    }

    @Test
    void leTechnicienNeVoitPasLesAlertes() throws Exception {
        Long id = idDeLAlerte(Metrique.BATTERIE_PCT);
        mvc.perform(get("/api/alertes").with(role("TECHNICIEN"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/alertes/{id}", id).with(role("TECHNICIEN"))).andExpect(status().isForbidden());
        mvc.perform(get("/ws").with(role("TECHNICIEN"))).andExpect(status().isForbidden());
    }

    @Test
    void unResponsableNeVoitQueLesAlertesDeSaFiliale() throws Exception {
        mvc.perform(get("/api/alertes").with(responsable("TPUB")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].metrique").value("ECRAN_ACTIF"));
        mvc.perform(get("/api/alertes").with(responsable("AEROLINK")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].metrique").value("DEBIT_MBPS"));
        mvc.perform(get("/api/alertes").with(responsable("SPH_AIR")))
                .andExpect(jsonPath("$[*].metrique", containsInAnyOrder("BATTERIE_PCT")));
        mvc.perform(get("/api/alertes").with(responsable("TPOT"))).andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get("/api/alertes").with(responsable("TDC"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/alertes").with(responsable(null))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/alertes").param("statut", "OUVERTE").with(responsable("TPUB"))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void uneAlerteDUneAutreFilialeRepond404() throws Exception {
        Long batterie = idDeLAlerte(Metrique.BATTERIE_PCT);
        mvc.perform(get("/api/alertes/{id}", batterie).with(responsable("TPUB"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/alertes/{id}", batterie).with(responsable("AXGEN"))).andExpect(status().isOk());
    }

    @Test
    void seulsAdminEtOperateurAgissentSurLesAlertes() throws Exception {
        Long id = idDeLAlerte(Metrique.BATTERIE_PCT);
        for (String r : new String[]{"RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"}) {
            mvc.perform(post("/api/alertes/{id}/acquitter", id).with(role(r))).andExpect(status().isForbidden());
            mvc.perform(post("/api/alertes/{id}/resoudre", id).with(role(r))).andExpect(status().isForbidden());
            mvc.perform(post("/api/alertes/{id}/cloturer", id).with(role(r))).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/alertes/{id}/acquitter", id).with(role("OPERATEUR"))).andExpect(status().isOk());
        mvc.perform(post("/api/alertes/{id}/resoudre", id).with(role("ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void lesReglesSontLisiblesParAdminOperateurEtResponsables() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR", "RESPONSABLE_FILIALE"}) {
            mvc.perform(get("/api/regles").with(role(r))).andExpect(status().isOk());
        }
        for (String r : new String[]{"TECHNICIEN", "DIRECTION"}) {
            mvc.perform(get("/api/regles").with(role(r))).andExpect(status().isForbidden());
        }
    }

    @Test
    void seulLAdminModifieLesRegles() throws Exception {
        Long id = regles.findAllByOrderByIdAsc().get(0).getId();
        String corps = """
                {"nom": "Batterie faible", "metrique": "BATTERIE_PCT", "operateur": "INFERIEUR", "seuil": 25,
                 "severite": "MAJEURE", "active": true}""";
        for (String r : new String[]{"OPERATEUR", "RESPONSABLE_FILIALE", "TECHNICIEN", "DIRECTION"}) {
            mvc.perform(put("/api/regles/{id}", id).with(role(r)).contentType(MediaType.APPLICATION_JSON).content(corps))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/regles").with(role(r)).contentType(MediaType.APPLICATION_JSON).content(corps))
                    .andExpect(status().isForbidden());
            mvc.perform(delete("/api/regles/{id}", id).with(role(r))).andExpect(status().isForbidden());
        }
        mvc.perform(put("/api/regles/{id}", id).with(role("ADMIN")).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seuil").value(25.0));
    }

    @Test
    void leCompteDuSimulateurNAccedePasAuxAlertes() throws Exception {
        mvc.perform(get("/api/alertes").with(role("SIMULATEUR"))).andExpect(status().isForbidden());
        for (String r : List.of(TOUS)) {
            mvc.perform(get("/api/alertes").with(role(r)))
                    .andExpect(r.equals("TECHNICIEN") ? status().isForbidden() : status().isOk());
        }
    }
}
