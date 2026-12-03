package tn.tukhnanutha.rapports.web;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.rapports.service.IngestionService;
import tn.tukhnanutha.rapports.stockage.AgregatHoraireRepository;
import tn.tukhnanutha.rapports.stockage.AlerteRapportRepository;
import tn.tukhnanutha.rapports.stockage.AnomalieRapport;
import tn.tukhnanutha.rapports.stockage.AnomalieRapportRepository;
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.PredictionRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.rapports.web.JeuDeDonnees.jeton;

/**
 * Prédictions de l'IA dans les rapports (BF8) : pannes anticipées et temps gagné (DIRECTION), prédictions du métier de
 * chaque filiale dans son espace, exports. Données : JeuDeDonnees + une alerte préventive ouverte 2 min avant l'alerte
 * « Batterie critique » de TN-TUN-002, et les messages du topic « predictions ».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(JeuDeDonnees.class)
class PredictionsRapportTest {

    @Autowired MockMvc mvc;
    @Autowired IngestionService ingestion;
    @Autowired PorteurRapportRepository porteurs;
    @Autowired TransitionParcRepository parc;
    @Autowired TransitionStatutRepository statuts;
    @Autowired AgregatHoraireRepository agregats;
    @Autowired AudienceHeureRepository audiences;
    @Autowired AlerteRapportRepository alertes;
    @Autowired CommandeRapportRepository commandes;
    @Autowired InterventionRapportRepository interventions;
    @Autowired PredictionRapportRepository predictions;
    @Autowired AnomalieRapportRepository anomalies;

    static String prediction(String code, String horodatage, double batterie, double autonomie, int risque,
                             boolean anomalie, String metrique, String explication, String anomalieExplication) {
        return """
                {"porteurCode":"%s","type":"D","ville":"Tunis","horodatage":"%s","heureSimulee":"21:00","batteriePct":%s,
                 "autonomieH":%s,"autonomieExplication":"…","risque":%d,"risqueExplication":"…","anomalie":%s,
                 "scoreAnomalie":0.62,"metriqueEnCause":%s,"metriqueAlerte":"%s","explication":"%s",
                 "anomalieExplication":%s,"modeleEntraineLe":"2026-10-30T09:00:00Z"}"""
                .formatted(code, horodatage, batterie, autonomie, risque, anomalie,
                        metrique == null ? "null" : "\"" + metrique + "\"",
                        "ECRAN".equals(metrique) ? "ECRAN_ACTIF" : "BATTERIE_PCT", explication,
                        anomalieExplication == null ? "null" : "\"" + anomalieExplication + "\"");
    }

    @BeforeEach
    void preparer() {
        JeuDeDonnees.vider(porteurs, parc, statuts, agregats, audiences, alertes, commandes, interventions);
        predictions.deleteAll();
        anomalies.deleteAll();
        JeuDeDonnees.charger(ingestion);
        ingestion.traiterAlerte("""
                {"type":"NOUVELLE","alerte":{"id":10,"porteurCode":"TN-TUN-002","regleId":0,"regleNom":"Prédiction IA : autonomie",
                 "metrique":"BATTERIE_PCT","severite":"MINEURE","statut":"OUVERTE","message":"Autonomie prévue 2,4 h",
                 "ouverteAt":"2026-10-30T10:58:00Z","acquitteeAt":null,"resolueAt":null,"type":"PREDICTION"}}""");
        ingestion.traiterPredictions(List.of(
                prediction("TN-SOU-001", "2026-10-30T11:58:00Z", 70, 20, 12, true, "ECRAN", "Anomalie : écran éteint",
                        "Écran éteint alors qu'il devrait être allumé"),
                prediction("TN-TUN-002", "2026-10-30T11:59:00Z", 22, 1.2, 76, false, null,
                        "Autonomie prévue : 1,2 h avant de passer sous 20 %", null),
                prediction("TN-SOU-001", "2026-10-30T11:59:00Z", 70, 20, 14, true, "ECRAN", "Anomalie : écran éteint",
                        "Écran éteint alors qu'il devrait être allumé")));
        // message en retard : ignoré
        ingestion.traiterPredictions(List.of(prediction("TN-TUN-002", "2026-10-30T11:00:00Z", 60, 20, 3, false, null,
                "ancienne", null)));
    }

    @Test
    void lIngestionGardeLaDernierePredictionEtRegroupeLesAnomalies() {
        assertEquals(76, predictions.findById("TN-TUN-002").orElseThrow().getRisque());
        List<AnomalieRapport> liste = anomalies.findAll();
        assertEquals(1, liste.size(), "deux prédictions anormales consécutives : une seule anomalie");
        assertEquals(Instant.parse("2026-10-30T11:58:00Z"), liste.get(0).getDebut());
        assertEquals(Instant.parse("2026-10-30T11:59:00Z"), liste.get(0).getFin());
        assertEquals("PREDICTION", alertes.findById(10L).orElseThrow().getType());
    }

    @Test
    void laDirectionVoitLesPannesAnticipeesEtLesPorteursARisque() throws Exception {
        for (String role : new String[]{"DIRECTION", "ADMIN"}) {
            mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").with(jeton("d", role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.predictions.pannes").value(2))
                    .andExpect(jsonPath("$.predictions.anticipees").value(1))
                    .andExpect(jsonPath("$.predictions.tauxAnticipation").value(50.0))
                    .andExpect(jsonPath("$.predictions.gainMoyenSecondes").value(120.0))
                    .andExpect(jsonPath("$.predictions.gainMoyenTexte").value("2 min"))
                    .andExpect(jsonPath("$.predictions.alertesPreventives").value(1))
                    .andExpect(jsonPath("$.predictions.porteursARisque[0].code").value("TN-TUN-002"))
                    .andExpect(jsonPath("$.predictions.porteursARisque[0].risque").value(76))
                    .andExpect(jsonPath("$.predictions.synthese").value("L'IA a anticipé 1 panne sur 2 (50 %), en moyenne"
                            + " 2 min avant l'alerte ; le Porteur le plus à risque est TN-TUN-002 (Tunis), 76/100."));
        }
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.predictions").doesNotExist());
    }

    @Test
    void chaqueFilialeVoitLesPredictionsDeSonMetier() throws Exception {
        mvc.perform(get("/api/rapports/espace").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.synthese", hasItem("L'IA prévoit 1 Porteur à risque de panne de batterie : "
                        + "TN-TUN-002 (Tunis) pourrait passer sous 20 % dans 1,2 h simulées (risque 76/100).")))
                .andExpect(jsonPath("$.details[?(@.titre == \"Prédictions de l'IA : batteries à risque\")].lignes[0][0]")
                        .value("TN-TUN-002"));
        mvc.perform(get("/api/rapports/espace").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(jsonPath("$.synthese", hasItem("L'IA a détecté 1 anomalie d'écran sur 1 Porteur ; la plus "
                        + "récente : TN-SOU-001 (Sousse), écran éteint alors qu'il devrait être allumé.")));
        mvc.perform(get("/api/rapports/espace").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.aero", "RESPONSABLE_FILIALE", "AEROLINK")))
                .andExpect(jsonPath("$.synthese", hasItem("L'IA n'a détecté aucune anomalie de débit sur la période.")));
        mvc.perform(get("/api/rapports/espace").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tpot", "RESPONSABLE_FILIALE", "TPOT")))
                .andExpect(jsonPath("$.synthese", hasItem("L'IA a émis 1 alerte préventive sur la période et anticipé "
                        + "1 panne sur 2 (50 %), en moyenne 2 min avant l'alerte.")))
                .andExpect(jsonPath("$.details[?(@.titre == \"Pannes anticipées par l'IA\")].lignes[0][5]").value("2 min"));
    }

    @Test
    void lExportPdfContientLesPredictions() throws Exception {
        byte[] pdf = mvc.perform(get("/api/rapports/export").param("format", "pdf").param("periode", "AUJOURDHUI")
                        .with(jeton("d", "DIRECTION")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        PdfReader lecteur = new PdfReader(pdf);
        StringBuilder texte = new StringBuilder();
        for (int page = 1; page <= lecteur.getNumberOfPages(); page++) {
            texte.append(new PdfTextExtractor(lecteur).getTextFromPage(page));
        }
        assertTrue(texte.toString().contains("IA prédictive"), texte.toString());
        assertTrue(texte.toString().contains("TN-TUN-002"));
    }
}
