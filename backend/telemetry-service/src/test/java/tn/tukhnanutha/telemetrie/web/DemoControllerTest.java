package tn.tukhnanutha.telemetrie.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.tukhnanutha.telemetrie.demo.CommandePanne;
import tn.tukhnanutha.telemetrie.demo.EnvoiPannes;
import tn.tukhnanutha.telemetrie.demo.PanneSimulee;
import tn.tukhnanutha.telemetrie.demo.SimulateurInjoignableException;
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
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class DemoControllerTest {

    /** Remplace MQTT : garde les commandes, ou simule un broker injoignable. */
    static class EnvoiMemoire implements EnvoiPannes {
        final List<CommandePanne> envoyees = new ArrayList<>();
        boolean injoignable;

        @Override
        public void envoyer(CommandePanne commande) {
            if (injoignable) {
                throw new SimulateurInjoignableException(new IllegalStateException("broker MQTT tcp://mosquitto:1883 non connecté"));
            }
            envoyees.add(commande);
        }
    }

    @TestConfiguration
    static class ConfigTest {
        @Bean
        @Primary
        EnvoiMemoire envoiTest() {
            return new EnvoiMemoire();
        }

        /** Ces tests portent sur le métier : jeton ADMIN par défaut (droits testés dans SecuriteTelemetrieTest). */
        @Bean
        MockMvcBuilderCustomizer jetonAdminParDefaut() {
            return b -> b.defaultRequest(MockMvcRequestBuilders.get("/")
                    .with(SecurityMockMvcRequestPostProcessors.jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        }
    }

    @Autowired MockMvc mvc;
    @Autowired EnvoiMemoire envoi;
    @Autowired TelemetrieService service;
    @Autowired RegistreParcService registre;
    @Autowired PorteurRepository porteurs;
    @Autowired MesureRepository mesures;
    @Autowired AlerteActiveRepository alertes;

    @BeforeEach
    void preparer() {
        mesures.deleteAll();
        alertes.deleteAll();
        porteurs.deleteAll();
        envoi.envoyees.clear();
        envoi.injoignable = false;
    }

    private void porteurSimule(String code, String type, StatutParc statut, boolean aEmis) {
        var fiche = new FichePorteur(code, TypePorteur.valueOf(type), "Sousse", 35.8, 10.6, statut, LocalDate.now(), null);
        registre.appliquer(new EvenementParc(TypeEvenementParc.AJOUT, code, Instant.now(), "parc-service", null, fiche));
        if (aEmis) {
            service.enregistrer(new TelemetrieMessage(code, type, "Sousse", 35.8, 10.6, Instant.now(), "12:00",
                    80, 300, 40, 150, 25, 70, true, 24, 55, 18, false, null));
        }
    }

    private ResultActions demander(String corps) throws Exception {
        return mvc.perform(post("/api/demo/pannes").contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    @Test
    void unePanneEstTransmiseAuSimulateur() throws Exception {
        porteurSimule("TN-SOU-001", "B", StatutParc.EN_SERVICE, true);

        demander("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"BATTERIE\",\"dureeTicks\":30}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.panne").value("BATTERIE"))
                .andExpect(jsonPath("$.dureeTicks").value(30));

        assertEquals(List.of(new CommandePanne("TN-SOU-001", PanneSimulee.BATTERIE, 30)), envoi.envoyees);
    }

    @Test
    void laDureeParDefautEstDeVingtEnvoisEtAucuneRepare() throws Exception {
        porteurSimule("TN-SOU-002", "B", StatutParc.EN_SERVICE, true);
        demander("{\"porteurCode\":\"TN-SOU-002\",\"panne\":\"AUCUNE\"}").andExpect(status().isAccepted());
        assertEquals(new CommandePanne("TN-SOU-002", PanneSimulee.AUCUNE, 20), envoi.envoyees.get(0));
    }

    @Test
    void unPorteurInconnuNonSimuleOuRetireDonne404() throws Exception {
        porteurSimule("TN-SOU-003", "B", StatutParc.PLANIFIE, false);
        porteurSimule("TN-SOU-004", "B", StatutParc.EN_SERVICE, true);
        registre.appliquer(new EvenementParc(TypeEvenementParc.RETRAIT, "TN-SOU-004", Instant.now(), "parc-service", null,
                new FichePorteur("TN-SOU-004", TypePorteur.B, "Sousse", 35.8, 10.6, StatutParc.RETIRE, LocalDate.now(), null)));

        demander("{\"porteurCode\":\"TN-INCONNU\",\"panne\":\"RESEAU\"}").andExpect(status().isNotFound());
        demander("{\"porteurCode\":\"TN-SOU-003\",\"panne\":\"RESEAU\"}").andExpect(status().isNotFound());
        demander("{\"porteurCode\":\"TN-SOU-004\",\"panne\":\"RESEAU\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail", containsString("TN-SOU-004")));
        assertEquals(List.of(), envoi.envoyees);
    }

    @Test
    void echecDeLaProchaineCommande() throws Exception {
        porteurSimule("TN-SOU-008", "D", StatutParc.EN_SERVICE, true);
        demander("{\"porteurCode\":\"TN-SOU-008\",\"panne\":\"ECHEC_COMMANDE\"}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.panne").value("ECHEC_COMMANDE"));
        assertEquals(PanneSimulee.ECHEC_COMMANDE, envoi.envoyees.get(envoi.envoyees.size() - 1).panne());
    }

    @Test
    void degradationLenteDeLaBatterie() throws Exception {
        porteurSimule("TN-SOU-009", "B", StatutParc.EN_SERVICE, true);
        demander("{\"porteurCode\":\"TN-SOU-009\",\"panne\":\"DEGRADATION_BATTERIE\"}")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.panne").value("DEGRADATION_BATTERIE"));
        assertEquals(PanneSimulee.DEGRADATION_BATTERIE, envoi.envoyees.get(envoi.envoyees.size() - 1).panne());
    }

    @Test
    void pasDePanneDEcranSurUnTypeD() throws Exception {
        porteurSimule("TN-SOU-005", "D", StatutParc.EN_SERVICE, true);
        demander("{\"porteurCode\":\"TN-SOU-005\",\"panne\":\"ECRAN\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("TN-SOU-005 est de type D : il n'a pas d'écran"));
        demander("{\"porteurCode\":\"TN-SOU-005\",\"panne\":\"BATTERIE\"}").andExpect(status().isAccepted());
    }

    @Test
    void uneDemandeInvalideDonne400() throws Exception {
        porteurSimule("TN-SOU-006", "B", StatutParc.EN_SERVICE, true);
        demander("{\"porteurCode\":\"TN-SOU-006\",\"panne\":\"EXPLOSION\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("types de panne acceptés : BATTERIE, ECRAN, RESEAU, CAPTEURS_METEO, AUCUNE")));
        demander("{\"porteurCode\":\"TN-SOU-006\",\"panne\":\"BATTERIE\",\"dureeTicks\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("au moins 1 envoi")));
        demander("{\"panne\":\"BATTERIE\"}").andExpect(status().isBadRequest());
    }

    @Test
    void unBrokerInjoignableDonne503() throws Exception {
        porteurSimule("TN-SOU-007", "B", StatutParc.EN_SERVICE, true);
        envoi.injoignable = true;
        demander("{\"porteurCode\":\"TN-SOU-007\",\"panne\":\"BATTERIE\"}")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail", containsString("Simulateur injoignable")))
                .andExpect(jsonPath("$.detail", org.hamcrest.Matchers.not(containsString("mosquitto"))));
    }

    @Test
    void laConfigurationDeLaDemonstrationEstExposee() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/demo/configuration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periodeEnvoiSecondes").value(5))
                .andExpect(jsonPath("$.maxCommandesGroupe").value(200))
                .andExpect(jsonPath("$.dureeMaxEnvois").value(720));
    }
}
