package tn.tukhnanutha.rapports.web;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.rapports.domaine.Filiale;
import tn.tukhnanutha.rapports.service.IngestionService;
import tn.tukhnanutha.rapports.service.RapportsHebdomadaires;
import tn.tukhnanutha.rapports.stockage.AgregatHoraireRepository;
import tn.tukhnanutha.rapports.stockage.AlerteRapportRepository;
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.RapportHebdoRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.rapports.web.JeuDeDonnees.jeton;

/**
 * Espaces filiales : contenu de chaque espace (période « aujourd'hui », données de JeuDeDonnees), droits,
 * exports, rapports hebdomadaires.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(JeuDeDonnees.class)
class EspaceControllerTest {

    @Autowired MockMvc mvc;
    @Autowired IngestionService ingestion;
    @Autowired RapportsHebdomadaires hebdomadaires;
    @Autowired RapportHebdoRepository rapportsHebdo;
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
        rapportsHebdo.deleteAll();
        JeuDeDonnees.vider(porteurs, parc, statuts, agregats, audiences, alertes, commandes, interventions);
        JeuDeDonnees.charger(ingestion);
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder espace() {
        return get("/api/rapports/espace").param("periode", "AUJOURDHUI");
    }

    @Test
    void tpubVoitSesEcrans() throws Exception {
        mvc.perform(espace().with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filiale").value("TPUB"))
                .andExpect(jsonPath("$.titre").value("Mes écrans"))
                // seul SOU-001 (type A) a un écran ; TUN-002 est de type D
                .andExpect(jsonPath("$.synthese[0]").value("Votre écran fonctionne."))
                .andExpect(jsonPath("$.chiffres[0].texte").value("1 sur 1"))
                .andExpect(jsonPath("$.chiffres[1].libelle").value("Temps d'écran allumé"))
                .andExpect(jsonPath("$.chiffres[1].valeur").value(75.0))
                .andExpect(jsonPath("$.chiffres[1].atteint").value(false))
                .andExpect(jsonPath("$.porteurs.lignes", hasSize(1)))
                .andExpect(jsonPath("$.carte[0].code").value("TN-SOU-001"))
                .andExpect(jsonPath("$.carte[0].etat").value("OK"))
                .andExpect(jsonPath("$.incidents", hasSize(1)))
                .andExpect(jsonPath("$.incidents[0].description").value("Écran éteint"))
                .andExpect(jsonPath("$.incidents[0].etat").value("résolu"));
    }

    @Test
    void unResponsableNePeutPasDemanderUneAutreFiliale() throws Exception {
        mvc.perform(espace().param("filiale", "AEROLINK").with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filiale").value("TPUB"));
    }

    @Test
    void aerolinkVoitSonReseau() throws Exception {
        mvc.perform(espace().with(jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Mon réseau"))
                .andExpect(jsonPath("$.synthese[0]").value("Vos 2 Porteurs sont connectés."))
                .andExpect(jsonPath("$.chiffres[0].texte").value("2 sur 2"))
                .andExpect(jsonPath("$.chiffres[2].texte").value("50 Mbit/s"))
                .andExpect(jsonPath("$.chiffres[2].atteint").value(true))
                // l'alerte hors ligne de l'avant-veille est hors période
                .andExpect(jsonPath("$.incidents", hasSize(0)));
    }

    @Test
    void sphAirVoitSonEnergieEtLaRecommandation() throws Exception {
        mvc.perform(espace().with(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Mon énergie"))
                .andExpect(jsonPath("$.chiffres[0].valeur").value(80.0))
                .andExpect(jsonPath("$.chiffres[1].texte").value("0 sur 2"))
                .andExpect(jsonPath("$.incidents", hasSize(1)))
                .andExpect(jsonPath("$.incidents[0].description").value("Batterie faible"))
                .andExpect(jsonPath("$.recommandation", containsString("Faire contrôler les batteries de TN-TUN-002")));
    }

    @Test
    void aneoVoitSaMeteo() throws Exception {
        mvc.perform(espace().with(jeton("resp.aneo", "RESPONSABLE_FILIALE", "ANEO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Ma météo"))
                .andExpect(jsonPath("$.chiffres[0].texte").value("2 sur 2"))
                .andExpect(jsonPath("$.chiffres[1].valeur").value(24.0))
                .andExpect(jsonPath("$.synthese[1]", containsString("24 °C")));
    }

    @Test
    void tdcVoitLaCompletudeEtLesTrous() throws Exception {
        // une mesure par minute pendant 2 h, alors qu'une toutes les 5 s est attendue : 120 / 1440
        mvc.perform(espace().with(jeton("resp.tdc", "RESPONSABLE_FILIALE", "TDC")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Mes données"))
                .andExpect(jsonPath("$.chiffres[0].valeur").value(8.3))
                .andExpect(jsonPath("$.chiffres[2].valeur").value(2.0))
                .andExpect(jsonPath("$.incidents", hasSize(2)))
                .andExpect(jsonPath("$.incidents[0].duree").value("2 h"));
    }

    @Test
    void tpotVoitToutesLesAlertesEtLesCommandes() throws Exception {
        mvc.perform(espace().with(jeton("resp.tpot", "RESPONSABLE_FILIALE", "TPOT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Mes opérations"))
                // batterie (ouverte depuis 1 h) et hors ligne (avant-veille) : toutes deux en attente
                .andExpect(jsonPath("$.chiffres[0].texte").value("2 sur 2"))
                .andExpect(jsonPath("$.chiffres[1].valeur").value(10.0))
                .andExpect(jsonPath("$.chiffres[3].valeur").value(33.3))
                .andExpect(jsonPath("$.incidents", hasSize(2)))
                .andExpect(jsonPath("$.recommandation", containsString("à commencer par TN-TUN-002")));
    }

    @Test
    void laDirectionChoisitLaFiliale() throws Exception {
        mvc.perform(espace().with(jeton("direction", "DIRECTION")))
                .andExpect(status().isBadRequest());
        mvc.perform(espace().param("filiale", "INCONNUE").with(jeton("direction", "DIRECTION")))
                .andExpect(status().isBadRequest());
        mvc.perform(espace().param("filiale", "aneo").with(jeton("admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Ma météo"));
    }

    @Test
    void lesAutresRolesSontRefuses() throws Exception {
        mvc.perform(espace().with(jeton("operateur", "OPERATEUR"))).andExpect(status().isForbidden());
        mvc.perform(espace().with(jeton("technicien", "TECHNICIEN"))).andExpect(status().isForbidden());
        mvc.perform(espace().with(jeton("resp.x", "RESPONSABLE_FILIALE"))).andExpect(status().isForbidden());
        mvc.perform(espace().with(jeton("resp.x", "RESPONSABLE_FILIALE", "INCONNUE"))).andExpect(status().isForbidden());
        mvc.perform(espace()).andExpect(status().isUnauthorized());
    }

    @Test
    void rapportPdfEtExcelDeLEspace() throws Exception {
        byte[] pdf = mvc.perform(get("/api/rapports/espace/export").param("format", "pdf").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"rapport-aerolink-2026-10-29.pdf\""))
                .andReturn().getResponse().getContentAsByteArray();
        String texte = textePdf(pdf);
        for (String attendu : List.of("Mon réseau - rapport AEROLINK", "En bref", "Vos 2 Porteurs sont connectés.",
                "Recommandation", "Chiffres clés", "Débit moyen", "Vos Porteurs", "Incidents de la période",
                "Coupures de la période")) {
            assertTrue(texte.contains(attendu), "le PDF doit contenir « " + attendu + " »");
        }

        byte[] xlsx = mvc.perform(get("/api/rapports/espace/export").param("format", "xlsx").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook classeur = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            List<String> feuilles = new ArrayList<>();
            classeur.forEach(f -> feuilles.add(f.getSheetName()));
            assertEquals(List.of("Synthèse", "Porteurs", "Incidents"), feuilles.subList(0, 3));
            assertTrue(feuilles.contains("Porteurs les plus gourmands"));
            assertEquals("Mon énergie - SPH_AIR", classeur.getSheet("Synthèse").getRow(0).getCell(0).getStringCellValue());
        }
    }

    @Test
    void rapportsHebdomadairesGeneresUneSeuleFoisEtCloisonnes() throws Exception {
        // vendredi 30/10 : la semaine due est celle du lundi 19/10 (lundi 26/10 n'est pas terminée)
        assertEquals(LocalDate.of(2026, 10, 19), hebdomadaires.semaineDue());
        assertEquals(Filiale.values().length, hebdomadaires.genererManquants());
        assertEquals(0, hebdomadaires.genererManquants(), "rattrapage idempotent");

        mvc.perform(get("/api/rapports/hebdomadaires").with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].filiale").value("TPUB"))
                .andExpect(jsonPath("$[0].debut").value("2026-10-19"))
                .andExpect(jsonPath("$[0].fin").value("2026-10-25"));

        long tpub = hebdomadaires.historique(Filiale.TPUB).get(0).id();
        long aneo = hebdomadaires.historique(Filiale.ANEO).get(0).id();
        byte[] pdf = mvc.perform(get("/api/rapports/hebdomadaires/" + tpub).param("format", "pdf")
                        .with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"rapport-hebdo-tpub-2026-10-19.pdf\""))
                .andReturn().getResponse().getContentAsByteArray();
        assertTrue(textePdf(pdf).contains("Mes écrans - rapport TPUB"));
        mvc.perform(get("/api/rapports/hebdomadaires/" + aneo).param("format", "xlsx")
                        .with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/rapports/hebdomadaires/" + aneo).param("format", "xlsx").param("filiale", "ANEO")
                        .with(jeton("direction", "DIRECTION")))
                .andExpect(status().isOk());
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
}
