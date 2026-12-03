package tn.tukhnanutha.telemetrie.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.MesureRepository;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.diffusion.EvenementAlerteRecu;
import tn.tukhnanutha.telemetrie.domaine.Severite;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import tn.tukhnanutha.telemetrie.parc.EvenementParc;
import tn.tukhnanutha.telemetrie.parc.FichePorteur;
import tn.tukhnanutha.telemetrie.parc.TypeEvenementParc;
import tn.tukhnanutha.telemetrie.service.RegistreAlertesService;
import tn.tukhnanutha.telemetrie.service.RegistreParcService;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Les raisons d'un Porteur (/api/porteurs et /api/porteurs/{code}) sont filtrées comme les alertes :
 * un responsable de filiale ne voit pas, par ce biais, les problèmes des autres filiales.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RaisonsParFilialeTest {

    private static final String CODE = "TN-FIL-001";

    @TestConfiguration
    static class ConfigTest {
        @Bean
        @Primary
        HorlogeReglable horlogeTest() {
            return new HorlogeReglable(Instant.parse("2026-10-30T09:00:00Z"));
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TelemetrieService service;
    @Autowired RegistreParcService registreParc;
    @Autowired RegistreAlertesService registreAlertes;
    @Autowired PorteurRepository porteurs;
    @Autowired MesureRepository mesures;
    @Autowired AlerteActiveRepository alertes;
    @Autowired HorlogeReglable horloge;

    @BeforeEach
    void preparer() {
        mesures.deleteAll();
        alertes.deleteAll();
        porteurs.deleteAll();
        var fiche = new FichePorteur(CODE, TypePorteur.A, "Sousse", 35.8, 10.6, StatutParc.EN_SERVICE, LocalDate.now(), null);
        registreParc.appliquer(new EvenementParc(TypeEvenementParc.AJOUT, CODE, horloge.instant(), "parc-service", null, fiche));
        mesurer();
        alerte(1, "BATTERIE_PCT", Severite.MAJEURE, "Batterie faible : 15 % (seuil < 20 %)");
        alerte(2, "ECRAN_ACTIF", Severite.MAJEURE, "Écran éteint");
        alerte(3, "DEBIT_MBPS", Severite.MINEURE, "Débit faible : 3 Mbps (seuil < 5 Mbps)");
    }

    private void mesurer() {
        service.enregistrer(new TelemetrieMessage(CODE, "A", "Sousse", 35.8, 10.6, horloge.instant(), "12:00",
                15, 300, 40, 150, 25, 3, false, 24, 55, 18, false, null));
    }

    private void alerte(long id, String metrique, Severite severite, String message) {
        registreAlertes.appliquer(new EvenementAlerteRecu("NOUVELLE",
                new EvenementAlerteRecu.Alerte(id, CODE, metrique, severite, "OUVERTE", message, horloge.instant())));
    }

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static JwtRequestPostProcessor responsable(String filiale) {
        return jwt().jwt(j -> j.claim("filiale", filiale)).authorities(new SimpleGrantedAuthority("ROLE_RESPONSABLE_FILIALE"));
    }

    @Test
    void lesProfilsGlobauxVoientToutesLesRaisons() throws Exception {
        for (String r : new String[]{"ADMIN", "OPERATEUR", "TECHNICIEN", "DIRECTION"}) {
            mvc.perform(get("/api/porteurs/{code}", CODE).with(role(r)))
                    .andExpect(jsonPath("$.raisons", contains("Batterie faible : 15 % (seuil < 20 %)", "Écran éteint",
                            "Débit faible : 3 Mbps (seuil < 5 Mbps)")));
        }
    }

    @Test
    void unResponsableNeVoitQueLesRaisonsDeSaFiliale() throws Exception {
        mvc.perform(get("/api/porteurs/{code}", CODE).with(responsable("TPUB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("DEGRADE"))
                .andExpect(jsonPath("$.raisons", contains("Écran éteint")));
        mvc.perform(get("/api/porteurs/{code}", CODE).with(responsable("AEROLINK")))
                .andExpect(jsonPath("$.raisons", contains("Débit faible : 3 Mbps (seuil < 5 Mbps)")));
        mvc.perform(get("/api/porteurs/{code}", CODE).with(responsable("SPH_AIR")))
                .andExpect(jsonPath("$.raisons", contains("Batterie faible : 15 % (seuil < 20 %)")));
        mvc.perform(get("/api/porteurs/{code}", CODE).with(responsable("TPOT")))
                .andExpect(jsonPath("$.raisons", hasSize(3)));
        mvc.perform(get("/api/porteurs/{code}", CODE).with(responsable("TDC")))
                .andExpect(jsonPath("$.raisons", empty()));
    }

    @Test
    void laListeEstFiltreeDeLaMemeFacon() throws Exception {
        mvc.perform(get("/api/porteurs").with(responsable("TPUB")))
                .andExpect(jsonPath("$[0].code").value(CODE))
                .andExpect(jsonPath("$[0].raisons", contains("Écran éteint")));
        mvc.perform(get("/api/porteurs").with(role("ADMIN")))
                .andExpect(jsonPath("$[0].raisons.length()").value(3));
    }

    @Test
    void laRaisonHorsLigneNEstVueQueParAerolink() throws Exception {
        horloge.avancer(Duration.ofSeconds(31));
        service.detecterHorsLigne();

        mvc.perform(get("/api/porteurs/{code}", CODE).with(responsable("AEROLINK")))
                .andExpect(jsonPath("$.statut").value("HORS_LIGNE"))
                .andExpect(jsonPath("$.raisons", contains("Aucun signal depuis plus de 30 s")));
        mvc.perform(get("/api/porteurs/{code}", CODE).with(responsable("TPUB")))
                .andExpect(jsonPath("$.statut").value("HORS_LIGNE"))
                .andExpect(jsonPath("$.raisons", empty()));
        mvc.perform(get("/api/porteurs").with(responsable("SPH_AIR")))
                .andExpect(jsonPath("$[0].raisons", empty()));
    }
}
