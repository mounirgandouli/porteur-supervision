package tn.tukhnanutha.alertes.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.domaine.StatutParc;
import tn.tukhnanutha.alertes.dto.EvenementAlerte;
import tn.tukhnanutha.alertes.kafka.ChangementStatut;
import tn.tukhnanutha.alertes.kafka.EvenementParc;
import tn.tukhnanutha.alertes.kafka.MesureRecue;
import tn.tukhnanutha.alertes.service.AlerteService;
import tn.tukhnanutha.alertes.service.InitialisationRegles;
import tn.tukhnanutha.alertes.service.RegistreParc;
import tn.tukhnanutha.alertes.service.ResynchronisationAlertes;

import java.time.Duration;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({ConfigTestAlertes.class, ConfigJetonAdmin.class})
class AlerteControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AlerteService service;
    @Autowired AlerteRepository alertes;
    @Autowired RegleAlerteRepository regles;
    @Autowired InitialisationRegles initialisation;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired PublicateurAlertesMemoire kafka;
    @Autowired ResynchronisationAlertes resynchronisation;

    @BeforeEach
    void repartirDeZero() {
        alertes.deleteAll();
        regles.deleteAll();
        initialisation.installerSiVide();
        registre.vider();
        kafka.vider();
        horloge.regler(ConfigTestAlertes.DEPART);
    }

    private void mesure(String code, String type, double batterie, boolean ecran, double debit) {
        service.traiterMesure(new MesureRecue(code, type, horloge.instant(), horloge.instant(),
                batterie, 150, 10, debit, ecran, 24));
        horloge.avancer(Duration.ofSeconds(5));
    }

    private void mesure(String code, double batterie) {
        mesure(code, "B", batterie, true, 60);
    }

    private void statut(String code, String ancien, String nouveau) {
        service.traiterStatut(new ChangementStatut(code, ancien, nouveau, List.of(), horloge.instant()));
        horloge.avancer(Duration.ofSeconds(5));
    }

    private void parc(String type, String code, StatutParc statut) {
        service.appliquerEvenementParc(new EvenementParc(type, code, horloge.instant(),
                new EvenementParc.Fiche(code, statut)));
        horloge.avancer(Duration.ofSeconds(5));
    }

    private List<StatutAlerte> statutsDe(String code) {
        return alertes.findAll().stream().filter(a -> a.getPorteurCode().equals(code)).map(a -> a.getStatut()).toList();
    }

    @Test
    void lesReglesParDefautSontInstallees() throws Exception {
        mvc.perform(get("/api/regles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].nom").value("Batterie faible"))
                .andExpect(jsonPath("$[0].condition").value("< 20 %"))
                .andExpect(jsonPath("$[4].metrique").value("HORS_LIGNE"))
                .andExpect(jsonPath("$[4].severite").value("CRITIQUE"));
    }

    @Test
    void uneBatterieFaibleOuvreUneAlerteMajeurePublieeSurKafka() throws Exception {
        mesure("TN-SOU-001", 18.5);

        mvc.perform(get("/api/alertes").param("statut", "OUVERTE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].porteurCode").value("TN-SOU-001"))
                .andExpect(jsonPath("$[0].severite").value("MAJEURE"))
                .andExpect(jsonPath("$[0].statut").value("OUVERTE"))
                .andExpect(jsonPath("$[0].message").value("Batterie faible : 18,5 % (seuil < 20 %)"))
                .andExpect(jsonPath("$[0].ouverteAt").value("2026-10-29T12:00:00Z"));
        assertEquals(List.of(EvenementAlerte.Type.NOUVELLE), kafka.types());
        assertEquals("TN-SOU-001", kafka.publies().get(0).alerte().porteurCode());
    }

    @Test
    void uneSeuleAlerteActiveParPorteurEtParRegle() throws Exception {
        mesure("TN-SOU-002", 18);
        mesure("TN-SOU-002", 17);
        mesure("TN-SOU-002", 16);

        mvc.perform(get("/api/alertes"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].valeurDeclenchement").value(18.0))
                .andExpect(jsonPath("$[0].derniereValeur").value(16.0));
        assertEquals(1, kafka.publies().size(), "pas de nouvelle publication tant que l'alerte est active");

        // même règle, autre Porteur : nouvelle alerte
        mesure("TN-SOU-003", 15);
        assertEquals(2, alertes.count());
    }

    @Test
    void sousDixPourCentLesDeuxReglesBatterieSontDeclenchees() throws Exception {
        mesure("TN-SOU-004", 8);

        mvc.perform(get("/api/alertes").param("statut", "OUVERTE"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[?(@.severite == 'CRITIQUE')].message")
                        .value("Batterie critique : 8 % (seuil < 10 %)"));
    }

    @Test
    void leRetourDansLesSeuilsResoutAutomatiquement() throws Exception {
        mesure("TN-SOU-005", 8);
        mesure("TN-SOU-005", 15);   // la critique se résout, la majeure reste
        assertEquals(List.of(StatutAlerte.RESOLUE, StatutAlerte.OUVERTE).stream().sorted().toList(),
                statutsDe("TN-SOU-005").stream().sorted().toList());

        mesure("TN-SOU-005", 45);
        mvc.perform(get("/api/alertes").param("statut", "RESOLUE"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].resolutionAutomatique").value(true))
                .andExpect(jsonPath("$[0].commentaireResolution").value("Retour dans les seuils (45 %)"));

        // une nouvelle chute ouvre une nouvelle alerte
        mesure("TN-SOU-005", 19);
        mvc.perform(get("/api/alertes").param("statut", "OUVERTE")).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void auDemarrageLesAlertesActivesSontRepubliees() throws Exception {
        mesure("TN-SOU-014", 15);           // active
        mesure("TN-SOU-015", 15);
        mesure("TN-SOU-015", 60);           // résolue : pas republiée
        kafka.vider();

        assertEquals(1, resynchronisation.republierLesAlertesActives());

        assertEquals(List.of(EvenementAlerte.Type.MISE_A_JOUR), kafka.types());
        assertEquals("TN-SOU-014", kafka.publies().get(0).alerte().porteurCode());
        assertEquals(StatutAlerte.OUVERTE, kafka.publies().get(0).alerte().statut());
    }

    @Test
    void chaqueTransitionEstPublieeSurKafkaPasSeulementLesNouvelles() throws Exception {
        mesure("TN-SOU-013", 15);
        Long id = alertes.findAll().get(0).getId();
        mvc.perform(post("/api/alertes/{id}/acquitter", id));
        mesure("TN-SOU-013", 60);

        assertEquals(List.of(EvenementAlerte.Type.NOUVELLE, EvenementAlerte.Type.MISE_A_JOUR,
                EvenementAlerte.Type.MISE_A_JOUR), kafka.types());
        var statuts = kafka.publies().stream().map(e -> e.alerte().statut()).toList();
        assertEquals(List.of(StatutAlerte.OUVERTE, StatutAlerte.ACQUITTEE, StatutAlerte.RESOLUE), statuts);
    }

    @Test
    void lEcranEteintNAlertePasPourUnTypeD() {
        mesure("TN-SOU-006", "D", 80, false, 60);
        assertEquals(0, alertes.count());

        mesure("TN-SOU-007", "A", 80, false, 60);
        assertEquals(1, alertes.count());
        assertEquals("Écran éteint", alertes.findAll().get(0).getMessage());
    }

    @Test
    void unPorteurHorsLigneDeclencheUneAlerteCritiqueResolueASonRetour() throws Exception {
        statut("TN-SOU-008", "EN_SERVICE", "DEGRADE");
        assertEquals(0, alertes.count(), "DEGRADE seul : les règles portent sur les mesures");

        statut("TN-SOU-008", "DEGRADE", "HORS_LIGNE");
        mvc.perform(get("/api/alertes").param("statut", "OUVERTE"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].severite").value("CRITIQUE"))
                .andExpect(jsonPath("$[0].message").value("Porteur hors ligne"));

        statut("TN-SOU-008", "HORS_LIGNE", "EN_SERVICE");
        assertEquals(List.of(StatutAlerte.RESOLUE), statutsDe("TN-SOU-008"));
    }

    @Test
    void pasDAlertePourUnPorteurEnMaintenanceOuRetire() {
        parc("MAINTENANCE_DEBUT", "TN-SOU-009", StatutParc.EN_MAINTENANCE);
        mesure("TN-SOU-009", 5);
        statut("TN-SOU-009", "EN_SERVICE", "HORS_LIGNE");
        assertEquals(0, alertes.count());

        parc("RETRAIT", "TN-SOU-010", StatutParc.RETIRE);
        mesure("TN-SOU-010", 5);
        assertEquals(0, alertes.count());

        parc("MAINTENANCE_FIN", "TN-SOU-009", StatutParc.EN_SERVICE);
        mesure("TN-SOU-009", 5);
        assertEquals(2, alertes.count(), "de nouveau surveillé après la maintenance");
    }

    @Test
    void lePassageEnMaintenanceResoutLesAlertesAnterieuresSeulement() {
        mesure("TN-SOU-011", 15);
        var evenementMaintenance = horloge.instant();
        horloge.avancer(Duration.ofMinutes(10));
        // une alerte apparue après l'événement (cas de la relecture du topic au démarrage)
        mesure("TN-SOU-011", "A", 50, false, 60);

        service.appliquerEvenementParc(new EvenementParc("MAINTENANCE_DEBUT", "TN-SOU-011", evenementMaintenance,
                new EvenementParc.Fiche("TN-SOU-011", StatutParc.EN_MAINTENANCE)));

        var parMessage = alertes.findAll();
        assertEquals(StatutAlerte.RESOLUE, parMessage.stream().filter(a -> a.getMessage().startsWith("Batterie"))
                .findFirst().orElseThrow().getStatut());
        assertEquals(StatutAlerte.OUVERTE, parMessage.stream().filter(a -> a.getMessage().equals("Écran éteint"))
                .findFirst().orElseThrow().getStatut());
    }

    @Test
    void acquitterResoudreCloturer() throws Exception {
        mesure("TN-SOU-012", 15);
        Long id = alertes.findAll().get(0).getId();

        mvc.perform(post("/api/alertes/{id}/acquitter", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACQUITTEE"))
                .andExpect(jsonPath("$.acquitteeAt").exists());
        mvc.perform(post("/api/alertes/{id}/acquitter", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Seule une alerte ouverte")));

        // une alerte acquittée reste active : pas de doublon, et elle figure dans les actives
        mesure("TN-SOU-012", 14);
        mvc.perform(get("/api/alertes").param("statut", "OUVERTE").param("statut", "ACQUITTEE"))
                .andExpect(jsonPath("$", hasSize(1)));

        mvc.perform(post("/api/alertes/{id}/cloturer", id)).andExpect(status().isConflict());
        mvc.perform(post("/api/alertes/{id}/resoudre", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESOLUE"))
                .andExpect(jsonPath("$.resolutionAutomatique").value(false));
        mvc.perform(post("/api/alertes/{id}/cloturer", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("CLOTUREE"));
    }

    @Test
    void erreurs404Et400() throws Exception {
        mvc.perform(get("/api/alertes/9999")).andExpect(status().isNotFound());
        mvc.perform(post("/api/alertes/9999/acquitter")).andExpect(status().isNotFound());
        mvc.perform(get("/api/alertes").param("statut", "INCONNU")).andExpect(status().isBadRequest());
    }
}
