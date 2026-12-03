package tn.tukhnanutha.rapports.web;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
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
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.IncidentRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.io.ByteArrayInputStream;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.rapports.web.JeuDeDonnees.jeton;

/**
 * Incidents et SLA dans les rapports (BF11), horloge du jeu de données : 30/10/2026 12h00 UTC.
 * <ul>
 *   <li>Incident 1 : TN-SOU-001, écran (HAUTE), ouvert 10h00, acquitté 10h10 (délai 30 min), résolu 11h30, technicien « technicien ».</li>
 *   <li>Incident 2 : TN-TUN-002, batterie (CRITIQUE), ouvert 11h00, jamais acquitté (échéance 11h15 dépassée), escalade niveau 1.</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(JeuDeDonnees.class)
class IncidentsRapportTest {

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
    @Autowired IncidentRapportRepository incidents;

    static String incident(long id, String code, String priorite, String statut, String cree, String ackLe, String resoluLe,
                           boolean ackManque, String echeanceAck, String echeanceRes, String escalade, String metrique,
                           String technicien, String instantane) {
        return """
                {"id":%d,"numero":"INC-%04d","porteurCode":"%s","statut":"%s","priorite":"%s","creeLe":"%s","debutSla":"%s",
                 "echeanceAcquittement":"%s","echeanceResolution":"%s","acquitteLe":%s,"resoluLe":%s,"clotureLe":null,
                 "reouvertures":0,"resolutionProposee":false,"acquittementManque":%s,"resolutionManquee":false,
                 "escaladeMax":%s,"metriques":["%s"],"techniciens":[%s],"heureServeur":"%s","alertes":[],"evenements":[]}"""
                .formatted(id, id, code, statut, priorite, cree, cree, echeanceAck, echeanceRes,
                        ackLe == null ? "null" : "\"" + ackLe + "\"", resoluLe == null ? "null" : "\"" + resoluLe + "\"",
                        ackManque, escalade == null ? "null" : "\"" + escalade + "\"", metrique,
                        technicien == null ? "" : "\"" + technicien + "\"", instantane);
    }

    @BeforeEach
    void preparer() {
        nettoyer();
        JeuDeDonnees.charger(ingestion);
        ingestion.traiterIncident(incident(1, "TN-SOU-001", "HAUTE", "RESOLU", "2026-10-30T10:00:00Z", "2026-10-30T10:10:00Z",
                "2026-10-30T11:30:00Z", false, "2026-10-30T10:30:00Z", "2026-10-30T18:00:00Z", null, "ECRAN_ACTIF",
                "technicien", "2026-10-30T11:30:00Z"));
        ingestion.traiterIncident(incident(2, "TN-TUN-002", "CRITIQUE", "OUVERT", "2026-10-30T11:00:00Z", null, null,
                false, "2026-10-30T11:15:00Z", "2026-10-30T15:00:00Z", "ESCALADE_1", "BATTERIE_PCT", null,
                "2026-10-30T11:16:00Z"));
    }

    @AfterEach
    void nettoyer() {
        incidents.deleteAll();
        JeuDeDonnees.vider(porteurs, parc, statuts, agregats, audiences, alertes, commandes, interventions);
    }

    @Test
    void lAdminVoitTousLesIncidentsEtLesTauxDeSla() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").with(jeton("admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections").value(hasItem("INCIDENTS")))
                .andExpect(jsonPath("$.incidents.global.total").value(2))
                .andExpect(jsonPath("$.incidents.global.tauxAcquittement").value(50.0))
                .andExpect(jsonPath("$.incidents.global.tauxResolution").value(100.0))
                .andExpect(jsonPath("$.incidents.global.delaiMoyenAcquittementMin").value(10.0))
                .andExpect(jsonPath("$.incidents.global.delaiMoyenResolutionMin").value(90.0))
                .andExpect(jsonPath("$.incidents.global.escalades1").value(1))
                .andExpect(jsonPath("$.incidents.global.escalades2").value(0))
                .andExpect(jsonPath("$.incidents.parPriorite[0].cle").value("CRITIQUE"))
                .andExpect(jsonPath("$.incidents.parPriorite[0].tauxAcquittement").value(0.0))
                .andExpect(jsonPath("$.incidents.parPriorite[1].cle").value("HAUTE"))
                .andExpect(jsonPath("$.incidents.parPriorite[1].tauxAcquittement").value(100.0))
                .andExpect(jsonPath("$.incidents.parTechnicien[0].cle").value("technicien"))
                .andExpect(jsonPath("$.incidents.synthese").value(org.hamcrest.Matchers.startsWith("2 incidents sur la période")));
    }

    @Test
    void laDirectionVoitLesIncidentsMaisLeTechnicienEtLOperateurNonLesRapports() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").with(jeton("direction", "DIRECTION")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.incidents.global.total").value(2));
        mvc.perform(get("/api/rapports/indicateurs").with(jeton("technicien", "TECHNICIEN"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/rapports/indicateurs").with(jeton("operateur", "OPERATEUR"))).andExpect(status().isForbidden());
    }

    @Test
    void unResponsableNeVoitQueLesIncidentsDeSaFilialeSansLeDetailParTechnicien() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidents.global.total").value(1))        // l'incident d'écran seulement
                .andExpect(jsonPath("$.incidents.global.tauxAcquittement").value(100.0))
                .andExpect(jsonPath("$.incidents.parTechnicien").doesNotExist());
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR")))
                .andExpect(jsonPath("$.incidents.global.total").value(1))        // l'incident de batterie seulement
                .andExpect(jsonPath("$.incidents.global.tauxAcquittement").value(0.0))
                .andExpect(jsonPath("$.incidents.global.escalades1").value(1));
    }

    @Test
    void tpotVoitToutAvecLesTechniciensEtTdcRienDuTout() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tpot", "RESPONSABLE_FILIALE", "TPOT")))
                .andExpect(jsonPath("$.incidents.global.total").value(2))
                .andExpect(jsonPath("$.incidents.parTechnicien[0].cle").value("technicien"));
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tdc", "RESPONSABLE_FILIALE", "TDC")))
                .andExpect(jsonPath("$.sections").value(not(hasItem("INCIDENTS"))))
                .andExpect(jsonPath("$.incidents").doesNotExist());
    }

    @Test
    void unInstantaneAncienNeFaitPasReculerUnIncident() {
        ingestion.traiterIncident(incident(2, "TN-TUN-002", "CRITIQUE", "OUVERT", "2026-10-30T11:00:00Z", null, null,
                false, "2026-10-30T11:15:00Z", "2026-10-30T15:00:00Z", null, "BATTERIE_PCT", null, "2026-10-30T11:05:00Z"));
        assertEquals("ESCALADE_1", incidents.findById(2L).orElseThrow().getEscaladeMax());
        // un instantané plus récent, lui, s'applique
        ingestion.traiterIncident(incident(2, "TN-TUN-002", "CRITIQUE", "ACQUITTE", "2026-10-30T11:00:00Z", "2026-10-30T11:30:00Z",
                null, true, "2026-10-30T11:15:00Z", "2026-10-30T15:00:00Z", "ESCALADE_1", "BATTERIE_PCT", null, "2026-10-30T11:31:00Z"));
        assertEquals("ACQUITTE", incidents.findById(2L).orElseThrow().getStatut());
        assertTrue(incidents.findById(2L).orElseThrow().isAcquittementManque());
    }

    @Test
    void unMessageIllisibleOuSansIdentifiantEstIgnore() {
        long avant = incidents.count();
        ingestion.traiterIncident("pas du JSON");
        ingestion.traiterIncident("{\"numero\":\"INC-9999\",\"porteurCode\":\"TN-SOU-001\"}");
        assertEquals(avant, incidents.count());
    }

    @Test
    void lesExportsPdfEtExcelContiennentLaSectionIncidents() throws Exception {
        byte[] pdf = mvc.perform(get("/api/rapports/export").param("format", "pdf").param("periode", "AUJOURDHUI")
                        .with(jeton("direction", "DIRECTION")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        PdfReader lecteur = new PdfReader(pdf);
        PdfTextExtractor extracteur = new PdfTextExtractor(lecteur);
        StringBuilder texte = new StringBuilder();
        for (int page = 1; page <= lecteur.getNumberOfPages(); page++) {
            texte.append(extracteur.getTextFromPage(page)).append('\n');
        }
        String t = texte.toString();
        assertTrue(t.contains("Incidents et SLA"), t);
        assertTrue(t.contains("SLA d'acquittement respecté"));
        assertTrue(t.contains("Critique"));

        byte[] xlsx = mvc.perform(get("/api/rapports/export").param("format", "xlsx").param("periode", "AUJOURDHUI")
                        .with(jeton("direction", "DIRECTION")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var classeur = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            assertTrue(classeur.getSheet("Incidents et SLA") != null, "feuille Incidents et SLA");
        }

        // un responsable TDC n'a pas la section dans ses exports
        byte[] pdfTdc = mvc.perform(get("/api/rapports/export").param("format", "pdf").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tdc", "RESPONSABLE_FILIALE", "TDC")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        PdfReader l2 = new PdfReader(pdfTdc);
        String t2 = new PdfTextExtractor(l2).getTextFromPage(1);
        assertTrue(!t2.contains("Incidents et SLA"));
    }
}
