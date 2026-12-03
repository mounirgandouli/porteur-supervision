package tn.tukhnanutha.rapports.web;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tn.tukhnanutha.rapports.service.IngestionService;
import tn.tukhnanutha.rapports.stockage.AgregatHoraireRepository;
import tn.tukhnanutha.rapports.stockage.AlerteRapportRepository;
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.rapports.web.JeuDeDonnees.jeton;

/** Exports relus comme le ferait l'utilisateur : texte du PDF (OpenPDF) et feuilles du classeur (POI). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(JeuDeDonnees.class)
class ExportTest {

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

    @BeforeEach
    void preparer() {
        JeuDeDonnees.vider(porteurs, parc, statuts, agregats, audiences, alertes, commandes, interventions);
        JeuDeDonnees.charger(ingestion);
    }

    private MvcResult exporter(String format, JwtRequestPostProcessor jeton) throws Exception {
        return mvc.perform(get("/api/rapports/export").param("format", format).param("periode", "AUJOURDHUI")
                        .param("ville", "Sousse").with(jeton))
                .andExpect(status().isOk())
                .andReturn();
    }

    private static String textePdf(byte[] pdf) throws Exception {
        PdfReader lecteur = new PdfReader(pdf);
        StringBuilder texte = new StringBuilder();
        PdfTextExtractor extracteur = new PdfTextExtractor(lecteur);
        for (int page = 1; page <= lecteur.getNumberOfPages(); page++) {
            texte.append(extracteur.getTextFromPage(page)).append('\n');
        }
        return texte.toString();
    }

    @Test
    void rapportPdfCompletPourLaDirection() throws Exception {
        MvcResult r = mvc.perform(get("/api/rapports/export").param("format", "pdf").param("periode", "AUJOURDHUI")
                        .param("ville", "Sousse").with(jeton("direction", "DIRECTION")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"rapport-aujourdhui-2026-10-29.pdf\""))
                .andReturn();
        byte[] pdf = r.getResponse().getContentAsByteArray();
        assertEquals("%PDF", new String(pdf, 0, 4));
        String texte = textePdf(pdf);
        for (String attendu : List.of("Rapport de supervision des Porteurs", "Aujourd'hui (30/10/2026)",
                "Ville : Sousse", "Disponibilité du parc", "Énergie", "Alertes", "Commandes à distance",
                "Interventions", "Audience Wi-Fi", "Tarek Technicien")) {
            assertTrue(texte.contains(attendu), "le PDF doit contenir « " + attendu + " »");
        }
        assertTrue(new PdfReader(pdf).getNumberOfPages() >= 2, "graphiques inclus");
    }

    @Test
    void rapportPdfDUnResponsableLimiteASaFiliale() throws Exception {
        String texte = textePdf(exporter("pdf", jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB"))
                .getResponse().getContentAsByteArray());
        assertTrue(texte.contains("Périmètre : filiale TPUB"));
        assertTrue(texte.contains("Disponibilité des écrans"));
        assertFalse(texte.contains("Énergie"), "pas d'énergie pour TPUB");
        assertFalse(texte.contains("Commandes à distance"));
        assertFalse(texte.contains("Temps EN_SERVICE"));
    }

    @Test
    void classeurExcelUneFeuilleParIndicateur() throws Exception {
        MvcResult r = exporter("xlsx", jeton("admin", "ADMIN"));
        assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                r.getResponse().getContentType());
        try (XSSFWorkbook classeur = new XSSFWorkbook(new ByteArrayInputStream(r.getResponse().getContentAsByteArray()))) {
            List<String> feuilles = new ArrayList<>();
            classeur.forEach(f -> feuilles.add(f.getSheetName()));
            assertEquals(List.of("Synthèse", "Disponibilité", "Énergie", "Alertes", "Commandes", "Interventions", "Audience", "IA prédictive", "Incidents et SLA"),
                    feuilles);
            Sheet synthese = classeur.getSheet("Synthèse");
            assertEquals("Rapport de supervision des Porteurs", synthese.getRow(0).getCell(0).getStringCellValue());
            assertEquals("Aujourd'hui (30/10/2026)", synthese.getRow(1).getCell(1).getStringCellValue());
            Sheet alertesFeuille = classeur.getSheet("Alertes");
            assertEquals("Alertes ouvertes", alertesFeuille.getRow(1).getCell(0).getStringCellValue());
            assertEquals(1.0, alertesFeuille.getRow(1).getCell(1).getNumericCellValue(), "Sousse : l'alerte écran");
            Sheet dispo = classeur.getSheet("Disponibilité");
            assertEquals("TN-SOU-001", dispo.getRow(1).getCell(0).getStringCellValue());
            assertEquals(75.0, dispo.getRow(1).getCell(3).getNumericCellValue());
        }
    }

    @Test
    void classeurExcelDUnResponsableSansLesFeuillesInterdites() throws Exception {
        MvcResult r = exporter("xlsx", jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK"));
        try (XSSFWorkbook classeur = new XSSFWorkbook(new ByteArrayInputStream(r.getResponse().getContentAsByteArray()))) {
            List<String> feuilles = new ArrayList<>();
            classeur.forEach(f -> feuilles.add(f.getSheetName()));
            assertEquals(List.of("Synthèse", "Disponibilité", "Alertes", "Interventions", "Audience", "Incidents et SLA"), feuilles);
            assertEquals("Filiale AEROLINK", classeur.getSheet("Synthèse").getRow(3).getCell(1).getStringCellValue());
        }
    }
}
