package tn.tukhnanutha.alertes.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.Alerte;
import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.domaine.Severite;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.domaine.StatutParc;
import tn.tukhnanutha.alertes.domaine.TypeAlerte;
import tn.tukhnanutha.alertes.dto.EvenementAlerte;
import tn.tukhnanutha.alertes.kafka.AbonnePredictions;
import tn.tukhnanutha.alertes.kafka.MesureRecue;
import tn.tukhnanutha.alertes.service.AlerteService;
import tn.tukhnanutha.alertes.service.InitialisationRegles;
import tn.tukhnanutha.alertes.service.RegistreParc;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Alertes préventives (BF8) à partir des messages JSON du topic « predictions » : ouverture sous 3 h d'autonomie ou
 * au-delà de 70/100 de risque, une seule par Porteur, résolution au retour à la normale, routage par filiale selon la
 * métrique en cause ; puis la vraie alerte « Batterie faible » quand la charge passe sous 20 %.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestAlertes.class)
class AlertesPreventivesTest {

    @Autowired MockMvc mvc;
    @Autowired AlerteService service;
    @Autowired AlerteRepository alertes;
    @Autowired RegleAlerteRepository regles;
    @Autowired InitialisationRegles initialisation;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired PublicateurAlertesMemoire publicateur;
    @Autowired ObjectMapper objectMapper;

    private AbonnePredictions abonne;

    @BeforeEach
    void preparer() {
        alertes.deleteAll();
        regles.deleteAll();
        initialisation.installerSiVide();
        registre.vider();
        horloge.regler(ConfigTestAlertes.DEPART);
        publicateur.vider();
        abonne = new AbonnePredictions(service, objectMapper);
    }

    /** Message tel que publié par ia-service (champs non lus compris). */
    private void prediction(String code, double autonomie, int risque, String metrique) {
        abonne.recevoir("""
                {"porteurCode":"%s","type":"B","ville":"Sousse","horodatage":"2026-10-29T12:00:00Z","heureSimulee":"21:12",
                 "batteriePct":34.5,"autonomieH":%s,"autonomieExplication":"…","risque":%d,"risqueExplication":"…",
                 "anomalie":true,"scoreAnomalie":0.61,"metriqueEnCause":"CONSOMMATION","metriqueAlerte":"%s",
                 "explication":"Autonomie prévue : 2,4 h avant de passer sous 20 %% — charge en baisse de 9 points par heure.",
                 "modeleEntraineLe":"2026-10-29T11:00:00Z"}""".formatted(code, autonomie, risque, metrique));
    }

    private List<Alerte> preventives(String code) {
        return alertes.findAll().stream().filter(a -> a.getPorteurCode().equals(code) && a.estPreventive())
                .sorted(Comparator.comparing(Alerte::getId)).toList();
    }

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static JwtRequestPostProcessor responsable(String filiale) {
        return jwt().jwt(j -> j.claim("filiale", filiale))
                .authorities(new SimpleGrantedAuthority("ROLE_RESPONSABLE_FILIALE"));
    }

    @Test
    void uneAutonomieSousTroisHeuresOuvreUneAlertePreventiveMineure() {
        prediction("TN-SOU-001", 5.0, 20, "BATTERIE_PCT");
        assertTrue(preventives("TN-SOU-001").isEmpty());

        prediction("TN-SOU-001", 2.4, 35, "BATTERIE_PCT");
        prediction("TN-SOU-001", 1.8, 50, "BATTERIE_PCT");
        List<Alerte> liste = preventives("TN-SOU-001");
        assertEquals(1, liste.size(), "une seule alerte préventive active par Porteur");
        Alerte a = liste.get(0);
        assertEquals(TypeAlerte.PREDICTION, a.getType());
        assertEquals(Severite.MINEURE, a.getSeverite());
        assertEquals(Metrique.BATTERIE_PCT, a.getMetrique());
        assertEquals(0L, a.getRegleId());
        assertEquals(2.4, a.getValeurDeclenchement());
        assertEquals(1.8, a.getDerniereValeur());
        assertTrue(a.getMessage().startsWith("Autonomie prévue 2,4 h, risque 35/100 : Autonomie prévue : 2,4 h"),
                a.getMessage());
        EvenementAlerte publie = publicateur.publies().get(0);
        assertEquals(EvenementAlerte.Type.NOUVELLE, publie.type());
        assertEquals(TypeAlerte.PREDICTION, publie.alerte().type());
    }

    @Test
    void unRisqueEleveOuvreUneAlerteRouteeSelonLaMetriqueEnCause() {
        prediction("TN-TUN-002", 12.0, 82, "ECRAN_ACTIF");
        Alerte a = preventives("TN-TUN-002").get(0);
        assertEquals(Metrique.ECRAN_ACTIF, a.getMetrique());
        assertEquals(82.0, a.getValeurDeclenchement());
        assertTrue(a.getMessage().startsWith("Risque de panne 82/100"));
    }

    @Test
    void retourALaNormaleResoutLAlertePreventive() {
        prediction("TN-SOU-001", 2.0, 30, "BATTERIE_PCT");
        prediction("TN-SOU-001", 3.5, 30, "BATTERIE_PCT");
        assertEquals(StatutAlerte.OUVERTE, preventives("TN-SOU-001").get(0).getStatut(), "marge : pas encore résolue");
        prediction("TN-SOU-001", 20.0, 5, "BATTERIE_PCT");
        Alerte a = preventives("TN-SOU-001").get(0);
        assertEquals(StatutAlerte.RESOLUE, a.getStatut());
        assertEquals("Prédiction revenue à la normale", a.getCommentaireResolution());
        prediction("TN-SOU-001", 2.0, 30, "BATTERIE_PCT");
        assertEquals(2, preventives("TN-SOU-001").size(), "nouvelle dégradation : nouvelle alerte");
    }

    @Test
    void unePredictionPerimeeNeDeclenchePasMaisPeutResoudreEtLeSilenceNeResoutPas() {
        prediction("TN-TST-001", 2, 80, "BATTERIE_PCT");
        horloge.avancer(Duration.ofSeconds(61));
        prediction("TN-TST-002", 2, 80, "BATTERIE_PCT");
        prediction("TN-TST-001", 24, 0, "BATTERIE_PCT");
        assertTrue(preventives("TN-TST-002").isEmpty());
        // la prédiction normale reçue en retard (périmée) résout quand même l'alerte déjà ouverte
        assertEquals(StatutAlerte.RESOLUE, preventives("TN-TST-001").get(0).getStatut());
    }

    @Test
    void sansPredictionFraicheUneAlertePasseEnPredictionIndisponiblePuisSeResout() {
        prediction("TN-TST-003", 2, 80, "BATTERIE_PCT");
        Alerte a = preventives("TN-TST-003").get(0);
        String messageInitial = a.getMessage();

        horloge.avancer(Duration.ofMinutes(4));
        service.verifierSilenceIa();
        assertEquals(messageInitial, preventives("TN-TST-003").get(0).getMessage(), "avant 5 min : rien ne change");

        horloge.avancer(Duration.ofMinutes(1));
        service.verifierSilenceIa();
        a = preventives("TN-TST-003").get(0);
        assertEquals(StatutAlerte.OUVERTE, a.getStatut());
        assertTrue(a.getMessage().startsWith("Prédiction indisponible depuis 5 min"), a.getMessage());
        assertTrue(a.getMessage().contains("Autonomie prévue 2,0 h, risque 80/100"), "le dernier état connu reste lisible");
        assertNotNull(a.getPredictionIndisponibleAt());
        int diffusions = publicateur.publies().size();
        service.verifierSilenceIa();
        assertEquals(diffusions, publicateur.publies().size(), "signalée une seule fois");

        horloge.avancer(Duration.ofMinutes(5));
        service.verifierSilenceIa();
        a = preventives("TN-TST-003").get(0);
        assertEquals(StatutAlerte.RESOLUE, a.getStatut());
        assertTrue(a.isResolutionAutomatique());
        assertTrue(a.getCommentaireResolution().startsWith("Prédiction indisponible depuis 10 min"),
                a.getCommentaireResolution());
    }

    @Test
    void uneNouvellePredictionFraicheEffaceLIndisponibilite() {
        prediction("TN-TST-004", 2, 80, "BATTERIE_PCT");
        horloge.avancer(Duration.ofMinutes(5));
        service.verifierSilenceIa();
        assertNotNull(preventives("TN-TST-004").get(0).getPredictionIndisponibleAt());
        // mesure fraîche : horodatage de la prédiction = maintenant
        abonne.recevoir("""
                {"porteurCode":"TN-TST-004","horodatage":"%s","mesureLe":"%s","autonomieH":2,"risque":80,
                 "metriqueAlerte":"BATTERIE_PCT","explication":"Retour de l'IA"}""".formatted(horloge.instant(), horloge.instant()));
        assertNull(preventives("TN-TST-004").get(0).getPredictionIndisponibleAt());
        horloge.avancer(Duration.ofMinutes(4));
        service.verifierSilenceIa();
        assertEquals(StatutAlerte.OUVERTE, preventives("TN-TST-004").get(0).getStatut());
        assertNull(preventives("TN-TST-004").get(0).getPredictionIndisponibleAt());
    }

    @Test
    void pasDAlertePreventiveEnMaintenance() {
        registre.enregistrer("TN-SOU-003", StatutParc.EN_MAINTENANCE);
        prediction("TN-SOU-003", 1.0, 90, "BATTERIE_PCT");
        assertTrue(preventives("TN-SOU-003").isEmpty());
    }

    @Test
    void lAlertePreventivePrecedeLaVraieAlerteBatterieFaible() {
        prediction("TN-SOU-004", 2.2, 40, "BATTERIE_PCT");
        horloge.avancer(Duration.ofSeconds(40));
        service.traiterMesure(new MesureRecue("TN-SOU-004", "B", horloge.instant(), horloge.instant(), 18, 50, 30, 3,
                true, 25));
        List<Alerte> actives = alertes.findByPorteurCodeAndStatutIn("TN-SOU-004", StatutAlerte.ACTIFS);
        Alerte preventive = actives.stream().filter(Alerte::estPreventive).findFirst().orElseThrow();
        Alerte faible = actives.stream().filter(a -> "Batterie faible".equals(a.getRegleNom())).findFirst().orElseThrow();
        assertTrue(preventive.getOuverteAt().isBefore(faible.getOuverteAt()));
        assertEquals(TypeAlerte.REGLE, faible.getType());
        assertEquals(StatutAlerte.OUVERTE, preventive.getStatut(), "la mesure n'efface pas l'alerte préventive");
    }

    @Test
    void routageParFiliale() throws Exception {
        prediction("TN-SOU-005", 2.0, 30, "BATTERIE_PCT");
        prediction("TN-TUN-006", 10.0, 80, "ECRAN_ACTIF");
        mvc.perform(get("/api/alertes").with(role("OPERATEUR"))).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/alertes").with(responsable("SPH_AIR"))).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].porteurCode").value("TN-SOU-005"))
                .andExpect(jsonPath("$[0].type").value("PREDICTION"))
                .andExpect(jsonPath("$[0].severite").value("MINEURE"));
        mvc.perform(get("/api/alertes").with(responsable("AXGEN"))).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/alertes").with(responsable("TPUB"))).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].porteurCode").value("TN-TUN-006"));
        mvc.perform(get("/api/alertes").with(responsable("AEROLINK"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/alertes").with(responsable("TPOT"))).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/alertes").with(role("TECHNICIEN"))).andExpect(status().isForbidden());
    }
}
