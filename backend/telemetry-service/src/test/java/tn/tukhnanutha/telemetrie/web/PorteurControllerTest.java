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
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.MesureRepository;
import tn.tukhnanutha.telemetrie.diffusion.EvenementAlerteRecu;
import tn.tukhnanutha.telemetrie.domaine.Severite;
import tn.tukhnanutha.telemetrie.service.RegistreAlertesService;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.diffusion.ChangementStatut;
import tn.tukhnanutha.telemetrie.diffusion.MesureDiffusee;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.StatutPorteur;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import tn.tukhnanutha.telemetrie.parc.EvenementParc;
import tn.tukhnanutha.telemetrie.parc.FichePorteur;
import tn.tukhnanutha.telemetrie.parc.TypeEvenementParc;
import tn.tukhnanutha.telemetrie.service.RegistreParcService;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PorteurControllerTest {

    private static final Instant DEPART = Instant.parse("2026-10-29T12:00:00Z");

    @TestConfiguration
    static class ConfigTest {
        @Bean
        @Primary
        HorlogeReglable horlogeTest() {
            return new HorlogeReglable(DEPART);
        }

        @Bean
        @Primary
        PublicateurConnexionsMemoire publicateurTest() {
            return new PublicateurConnexionsMemoire();
        }

        @Bean
        @Primary
        PublicateurSupervisionMemoire diffusionTest() {
            return new PublicateurSupervisionMemoire();
        }

        /** Ces tests portent sur le métier : jeton ADMIN par défaut (droits testés dans SecuriteTelemetrieTest). */
        @Bean
        MockMvcBuilderCustomizer jetonAdminParDefaut() {
            return b -> b.defaultRequest(MockMvcRequestBuilders.get("/")
                    .with(SecurityMockMvcRequestPostProcessors.jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TelemetrieService service;
    @Autowired RegistreParcService registre;
    @Autowired RegistreAlertesService registreAlertes;
    @Autowired AlerteActiveRepository alertesActives;
    @Autowired PorteurRepository porteurs;
    @Autowired MesureRepository mesures;
    @Autowired HorlogeReglable horloge;
    @Autowired PublicateurConnexionsMemoire connexions;
    @Autowired PublicateurSupervisionMemoire diffusion;

    @BeforeEach
    void viderLaBase() {
        mesures.deleteAll();
        alertesActives.deleteAll();
        porteurs.deleteAll();
        connexions.vider();
        diffusion.vider();
    }

    /** Simule un événement du topic « parc » portant la fiche du Porteur. */
    private void inscrire(TypeEvenementParc type, String code, String typePorteur, StatutParc statut,
                          double latitude, double longitude) {
        var fiche = new FichePorteur(code, TypePorteur.valueOf(typePorteur), "Sousse", latitude, longitude, statut,
                LocalDate.of(2026, 11, 1), null);
        registre.appliquer(new EvenementParc(type, code, horloge.instant(), "parc-service", null, fiche));
    }

    /** Simule un événement du topic « alertes » publié par le service Alertes. */
    private void alerte(long id, String code, String metrique, Severite severite, String statut, String message) {
        registreAlertes.appliquer(new EvenementAlerteRecu(statut.equals("OUVERTE") ? "NOUVELLE" : "MISE_A_JOUR",
                new EvenementAlerteRecu.Alerte(id, code, metrique, severite, statut, message, horloge.instant())));
    }

    private void inscrire(String code, String typePorteur, StatutParc statut) {
        inscrire(TypeEvenementParc.AJOUT, code, typePorteur, statut, 35.82, 10.63);
    }

    private TelemetrieMessage message(String code, String type, double batterie, boolean ecran) {
        return message(code, type, batterie, ecran, "14:30");
    }

    private TelemetrieMessage message(String code, String type, double batterie, boolean ecran, String heure) {
        return new TelemetrieMessage(code, type, "Sousse", 35.82, 10.63, horloge.instant(), heure,
                batterie, 300, 40, 150, 25, 70, ecran, 24, 55, 18, false, null);
    }

    /** Message d'un Porteur déjà en service dans le parc. */
    private void envoyer(String code, String type, double batterie, boolean ecran, String heure) {
        if (!porteurs.existsById(code)) {
            inscrire(code, type, StatutParc.EN_SERVICE);
        }
        assertTrue(service.enregistrer(message(code, type, batterie, ecran, heure)));
    }

    private void envoyer(String code, String type, double batterie, boolean ecran) {
        envoyer(code, type, batterie, ecran, "14:30");
    }

    @Test
    void unPorteurQuiEnvoieDesMesuresApparaitDansLaListe() throws Exception {
        envoyer("TN-SOU-001", "A", 80, true);

        mvc.perform(get("/api/porteurs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].code").value("TN-SOU-001"))
                .andExpect(jsonPath("$[0].statut").value("EN_SERVICE"))
                .andExpect(jsonPath("$[0].statutParc").value("EN_SERVICE"))
                .andExpect(jsonPath("$[0].productionW").value(340.0));
    }

    @Test
    void uneMesureHorsSeuilNeSuffitPlusLeStatutSuitLesAlertes() throws Exception {
        envoyer("TN-SOU-002", "C", 9, false);
        mvc.perform(get("/api/porteurs/TN-SOU-002"))
                .andExpect(jsonPath("$.statut").value("EN_SERVICE"))
                .andExpect(jsonPath("$.raisons", hasSize(0)));

        alerte(1, "TN-SOU-002", "BATTERIE_PCT", Severite.CRITIQUE, "OUVERTE", "Batterie critique : 9 % (seuil < 10 %)");
        mvc.perform(get("/api/porteurs/TN-SOU-002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("DEGRADE"))
                .andExpect(jsonPath("$.raisons[0]").value("Batterie critique : 9 % (seuil < 10 %)"));
    }

    @Test
    void uneAlerteMineureNeRendPasDegradeMaisFigureDansLesRaisons() throws Exception {
        envoyer("TN-SOU-019", "C", 80, true);
        alerte(2, "TN-SOU-019", "DEBIT_MBPS", Severite.MINEURE, "OUVERTE", "Débit faible : 3 Mbps (seuil < 5 Mbps)");

        mvc.perform(get("/api/porteurs/TN-SOU-019"))
                .andExpect(jsonPath("$.statut").value("EN_SERVICE"))
                .andExpect(jsonPath("$.raisons[0]").value("Débit faible : 3 Mbps (seuil < 5 Mbps)"));
    }

    @Test
    void uneAlerteAcquitteeGardeLeStatutDegradeEtSaResolutionLeLeve() throws Exception {
        envoyer("TN-SOU-020", "A", 80, false);
        alerte(3, "TN-SOU-020", "ECRAN_ACTIF", Severite.MAJEURE, "OUVERTE", "Écran éteint");
        alerte(4, "TN-SOU-020", "DEBIT_MBPS", Severite.MINEURE, "OUVERTE", "Débit faible : 3 Mbps (seuil < 5 Mbps)");
        alerte(3, "TN-SOU-020", "ECRAN_ACTIF", Severite.MAJEURE, "ACQUITTEE", "Écran éteint");
        mvc.perform(get("/api/porteurs/TN-SOU-020"))
                .andExpect(jsonPath("$.statut").value("DEGRADE"))
                .andExpect(jsonPath("$.raisons[0]").value("Écran éteint"))
                .andExpect(jsonPath("$.raisons", hasSize(2)));

        alerte(3, "TN-SOU-020", "ECRAN_ACTIF", Severite.MAJEURE, "RESOLUE", "Écran éteint");
        mvc.perform(get("/api/porteurs/TN-SOU-020"))
                .andExpect(jsonPath("$.statut").value("EN_SERVICE"))
                .andExpect(jsonPath("$.raisons", hasSize(1)));
        assertEquals(1, alertesActives.count());
    }

    @Test
    void lAlerteHorsLigneEtLaMaintenanceNeRendentPasDegrade() throws Exception {
        envoyer("TN-SOU-021", "B", 80, true);
        horloge.avancer(Duration.ofSeconds(31));
        service.detecterHorsLigne();
        alerte(5, "TN-SOU-021", "HORS_LIGNE", Severite.CRITIQUE, "OUVERTE", "Porteur hors ligne");
        alerte(6, "TN-SOU-021", "BATTERIE_PCT", Severite.MAJEURE, "OUVERTE", "Batterie faible : 15 % (seuil < 20 %)");
        mvc.perform(get("/api/porteurs/TN-SOU-021")).andExpect(jsonPath("$.statut").value("HORS_LIGNE"));

        // retour du signal : l'alerte « hors ligne » ne compte pas, la batterie faible si
        envoyer("TN-SOU-021", "B", 15, true);
        mvc.perform(get("/api/porteurs/TN-SOU-021"))
                .andExpect(jsonPath("$.statut").value("DEGRADE"))
                .andExpect(jsonPath("$.raisons", hasSize(1)));

        inscrire(TypeEvenementParc.MAINTENANCE_DEBUT, "TN-SOU-021", "B", StatutParc.EN_MAINTENANCE, 35.82, 10.63);
        envoyer("TN-SOU-021", "B", 15, true);
        mvc.perform(get("/api/porteurs/TN-SOU-021")).andExpect(jsonPath("$.statut").value("EN_SERVICE"));
    }

    @Test
    void unPorteurSilencieuxPasseHorsLigne() throws Exception {
        envoyer("TN-SOU-003", "B", 80, true);

        horloge.avancer(Duration.ofSeconds(31));
        service.detecterHorsLigne();

        mvc.perform(get("/api/porteurs/TN-SOU-003"))
                .andExpect(jsonPath("$.statut").value("HORS_LIGNE"));
    }

    @Test
    void lesMesuresSontRenduesDeLaPlusAncienneALaPlusRecente() throws Exception {
        for (int i = 0; i < 5; i++) {
            envoyer("TN-SOU-004", "A", 50 + i, true);
            horloge.avancer(Duration.ofSeconds(5));
        }

        mvc.perform(get("/api/porteurs/TN-SOU-004/mesures").param("limite", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].batteriePct").value(52.0))
                .andExpect(jsonPath("$[2].batteriePct").value(54.0));
    }

    @Test
    void lesStatistiquesComptentChaqueStatut() throws Exception {
        envoyer("TN-SOU-005", "A", 80, true);
        envoyer("TN-SOU-006", "B", 80, false);
        alerte(7, "TN-SOU-006", "ECRAN_ACTIF", Severite.MAJEURE, "OUVERTE", "Écran éteint");

        mvc.perform(get("/api/statistiques"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.enService").value(1))
                .andExpect(jsonPath("$.degrades").value(1))
                .andExpect(jsonPath("$.utilisateursWifi").value(50));
    }

    @Test
    void lHeureSimuleeLaPlusRecenteEstExposee() throws Exception {
        envoyer("TN-SOU-007", "A", 80, true, "14:30");
        horloge.avancer(Duration.ofSeconds(5));
        envoyer("TN-SOU-008", "C", 80, true, "14:54");

        mvc.perform(get("/api/statistiques"))
                .andExpect(jsonPath("$.heureSimulee").value("14:54"));
        mvc.perform(get("/api/porteurs/TN-SOU-007"))
                .andExpect(jsonPath("$.heureSimulee").value("14:30"));
    }

    @Test
    void unMessageSansHeureSimuleeEstAccepte() throws Exception {
        envoyer("TN-SOU-009", "B", 80, true, null);

        mvc.perform(get("/api/statistiques"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.heureSimulee").doesNotExist());
    }

    @Test
    void laTelemetrieDUnCodeNonEnregistreEstRejetee() throws Exception {
        assertFalse(service.enregistrer(message("TN-XXX-001", "A", 80, true)));

        assertEquals(0, mesures.count());
        assertFalse(porteurs.existsById("TN-XXX-001"), "plus de création automatique");
        mvc.perform(get("/api/porteurs")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void laTelemetrieDUnPorteurRetireEstRejetee() throws Exception {
        envoyer("TN-SOU-010", "B", 80, true);
        inscrire(TypeEvenementParc.RETRAIT, "TN-SOU-010", "B", StatutParc.RETIRE, 35.82, 10.63);

        assertFalse(service.enregistrer(message("TN-SOU-010", "B", 70, true)));

        assertEquals(1, mesures.count(), "seule la mesure d'avant le retrait est gardée");
        mvc.perform(get("/api/porteurs")).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/statistiques")).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void unPorteurPlanifiePasseEnServiceASonPremierMessage() throws Exception {
        inscrire("TN-SOU-011", "C", StatutParc.PLANIFIE);
        mvc.perform(get("/api/porteurs")).andExpect(jsonPath("$", hasSize(0)));

        assertTrue(service.enregistrer(message("TN-SOU-011", "C", 80, true)));
        assertTrue(service.enregistrer(message("TN-SOU-011", "C", 79, true)));

        mvc.perform(get("/api/porteurs/TN-SOU-011"))
                .andExpect(jsonPath("$.statutParc").value("EN_SERVICE"))
                .andExpect(jsonPath("$.statut").value("EN_SERVICE"));
        assertEquals(List.of("TN-SOU-011"), connexions.codes(), "une seule PREMIERE_CONNEXION");
    }

    @Test
    void laPositionVientDuRegistreDuParc() throws Exception {
        envoyer("TN-SOU-012", "A", 80, true);
        inscrire(TypeEvenementParc.DEPLACEMENT, "TN-SOU-012", "A", StatutParc.EN_SERVICE, 35.76, 10.81);

        // le simulateur envoie encore l'ancienne position pendant quelques secondes
        envoyer("TN-SOU-012", "A", 80, true);

        mvc.perform(get("/api/porteurs/TN-SOU-012"))
                .andExpect(jsonPath("$.latitude").value(35.76))
                .andExpect(jsonPath("$.longitude").value(10.81));
    }

    @Test
    void laSuppressionDuParcEffaceLePorteur() throws Exception {
        inscrire("TN-SOU-013", "D", StatutParc.PLANIFIE);
        registre.appliquer(new EvenementParc(TypeEvenementParc.SUPPRESSION, "TN-SOU-013", horloge.instant(),
                "parc-service", null, null));

        assertFalse(porteurs.existsById("TN-SOU-013"));
        assertFalse(service.enregistrer(message("TN-SOU-013", "D", 80, false)));
    }

    @Test
    void chaqueMesureAccepteeEstDiffuseeAvecLeTypeDuRegistre() {
        envoyer("TN-SOU-015", "D", 75, false, "09:15");

        assertEquals(1, diffusion.mesures().size());
        MesureDiffusee m = diffusion.mesures().get(0);
        assertEquals("TN-SOU-015", m.porteurCode());
        assertEquals(TypePorteur.D, m.type());
        assertEquals("Sousse", m.ville(), "la ville vient du registre du parc (rapports par ville)");
        assertEquals(35.82, m.latitude(), 1e-9, "la position aussi (cartes des espaces filiales)");
        assertEquals(75.0, m.batteriePct());
        assertEquals("09:15", m.heureSimulee());
        assertEquals(horloge.instant(), m.recueA());
    }

    @Test
    void uneMesureRejeteeNEstPasDiffusee() {
        assertFalse(service.enregistrer(message("TN-XXX-002", "A", 80, true)));
        assertEquals(List.of(), diffusion.mesures());
    }

    @Test
    void lesChangementsDeStatutSontDiffusesDontHorsLigne() {
        envoyer("TN-SOU-016", "B", 80, true);
        assertEquals(List.of(), diffusion.statuts(), "EN_SERVICE dès le départ : pas de changement");

        alerte(8, "TN-SOU-016", "BATTERIE_PCT", Severite.MAJEURE, "OUVERTE", "Batterie faible : 12 % (seuil < 20 %)");
        envoyer("TN-SOU-016", "B", 11, true);
        horloge.avancer(Duration.ofSeconds(31));
        service.detecterHorsLigne();
        horloge.avancer(Duration.ofSeconds(5));
        alerte(8, "TN-SOU-016", "BATTERIE_PCT", Severite.MAJEURE, "RESOLUE", "Batterie faible : 12 % (seuil < 20 %)");
        envoyer("TN-SOU-016", "B", 60, true);

        List<ChangementStatut> statuts = diffusion.statuts();
        assertEquals(3, statuts.size(), "une diffusion par changement, pas par mesure");
        assertEquals(StatutPorteur.EN_SERVICE, statuts.get(0).ancienStatut());
        assertEquals(StatutPorteur.DEGRADE, statuts.get(0).nouveauStatut());
        assertEquals(List.of("Batterie faible : 12 % (seuil < 20 %)"), statuts.get(0).raisons());
        assertEquals(StatutPorteur.DEGRADE, statuts.get(1).ancienStatut());
        assertEquals(StatutPorteur.HORS_LIGNE, statuts.get(1).nouveauStatut());
        assertEquals(StatutPorteur.HORS_LIGNE, statuts.get(2).ancienStatut());
        assertEquals(StatutPorteur.EN_SERVICE, statuts.get(2).nouveauStatut());
    }

    @Test
    void unPorteurEnMaintenanceHorsLigneEstCompteEnMaintenance() throws Exception {
        envoyer("TN-SOU-017", "D", 80, false);
        envoyer("TN-SOU-018", "B", 80, true);
        inscrire(TypeEvenementParc.MAINTENANCE_DEBUT, "TN-SOU-017", "D", StatutParc.EN_MAINTENANCE, 35.82, 10.63);
        horloge.avancer(Duration.ofSeconds(31));
        service.detecterHorsLigne();

        mvc.perform(get("/api/statistiques"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.enMaintenance").value(1))
                .andExpect(jsonPath("$.horsLigne").value(1))
                .andExpect(jsonPath("$.enService").value(0));
        // l'état technique reste exposé tel quel : c'est l'affichage qui privilégie la maintenance
        mvc.perform(get("/api/porteurs/TN-SOU-017"))
                .andExpect(jsonPath("$.statut").value("HORS_LIGNE"))
                .andExpect(jsonPath("$.statutParc").value("EN_MAINTENANCE"));
    }

    @Test
    void leModeEconomieEtLeContenuEcranSontExposes() throws Exception {
        inscrire("TN-SOU-022", "A", StatutParc.EN_SERVICE);
        service.enregistrer(new TelemetrieMessage("TN-SOU-022", "A", "Sousse", 35.82, 10.63, horloge.instant(), "12:00",
                80, 300, 40, 150, 25, 70, true, 24, 55, 18, true, "promo-ramadan"));

        mvc.perform(get("/api/porteurs/TN-SOU-022"))
                .andExpect(jsonPath("$.modeEconomie").value(true))
                .andExpect(jsonPath("$.contenuEcran").value("promo-ramadan"));
        mvc.perform(get("/api/porteurs"))
                .andExpect(jsonPath("$[0].modeEconomie").value(true));
    }

    @Test
    void unPorteurInconnuDonne404() throws Exception {
        mvc.perform(get("/api/porteurs/INCONNU")).andExpect(status().isNotFound());
    }

    @Test
    void unPorteurQuiNAEncoreRienEnvoyeDonne404() throws Exception {
        inscrire("TN-SOU-014", "B", StatutParc.PLANIFIE);
        mvc.perform(get("/api/porteurs/TN-SOU-014")).andExpect(status().isNotFound());

        service.enregistrer(message("TN-SOU-014", "B", 80, true));
        mvc.perform(get("/api/porteurs/TN-SOU-014"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batteriePct").value(80.0));
    }
}
