package tn.tukhnanutha.rapports.web;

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
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.rapports.web.JeuDeDonnees.jeton;

/** Ingestion des topics puis indicateurs du tableau de bord (valeurs attendues : voir JeuDeDonnees). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(JeuDeDonnees.class)
class RapportControllerTest {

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

    @Test
    void indicateursDuJourPourLaDirection() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").with(jeton("direction", "DIRECTION")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periode.libelle").value("Aujourd'hui (30/10/2026)"))
                .andExpect(jsonPath("$.villes", contains("Sousse", "Tunis")))
                .andExpect(jsonPath("$.types", contains("A", "D")))
                .andExpect(jsonPath("$.nombrePorteurs").value(2))
                .andExpect(jsonPath("$.filiale").doesNotExist())
                .andExpect(jsonPath("$.sections", hasSize(10)))
                // disponibilité : SOU-001 dégradé 30 min sur 2 h, TUN-002 toujours en service
                .andExpect(jsonPath("$.disponibilite.tauxEnService").value(87.5))
                .andExpect(jsonPath("$.disponibilite.tauxDegrade").value(12.5))
                .andExpect(jsonPath("$.disponibilite.tauxReseau").value(100.0))
                .andExpect(jsonPath("$.disponibilite.tauxEcrans").value(75.0))
                .andExpect(jsonPath("$.disponibilite.parPorteur[0].code").value("TN-SOU-001"))
                .andExpect(jsonPath("$.disponibilite.parPorteur[0].enService").value(75.0))
                .andExpect(jsonPath("$.disponibilite.parVille[1].libelle").value("Tunis"))
                .andExpect(jsonPath("$.disponibilite.evolution", hasSize(13)))
                // tranches à l'heure de Tunis : 10h-11h UTC = « 11h », SOU-001 dégradé la moitié du temps
                .andExpect(jsonPath("$.disponibilite.evolution[11].libelle").value("11h"))
                .andExpect(jsonPath("$.disponibilite.evolution[11].enService").value(75.0))
                .andExpect(jsonPath("$.disponibilite.evolution[12].enService").value(100.0))
                .andExpect(jsonPath("$.disponibilite.evolution[10].enService").doesNotExist())
                // énergie : 3600 W solaires, 1200 W éoliens, 1800 + 600 W consommés pendant ~2 h
                .andExpect(jsonPath("$.energie.solaireKwh").value(7.1))
                .andExpect(jsonPath("$.energie.eolienKwh").value(2.4))
                .andExpect(jsonPath("$.energie.consommationKwh").value(4.8))
                .andExpect(jsonPath("$.energie.bilanKwh").value(4.8))
                // alertes : l'alerte d'avant-hier est hors période
                .andExpect(jsonPath("$.alertes.total").value(2))
                .andExpect(jsonPath("$.alertes.parSeverite.CRITIQUE").value(1))
                .andExpect(jsonPath("$.alertes.parFiliale.TPUB").value(1))
                .andExpect(jsonPath("$.alertes.parFiliale.AEROLINK").value(0))
                .andExpect(jsonPath("$.alertes.delaiMoyenAcquittementMin").value(10.0))
                .andExpect(jsonPath("$.alertes.delaiMoyenResolutionMin").value(30.0))
                .andExpect(jsonPath("$.commandes.total").value(4))
                .andExpect(jsonPath("$.commandes.tauxReussite").value(33.3))
                .andExpect(jsonPath("$.commandes.parType[0].tauxReussite").value(50.0))
                .andExpect(jsonPath("$.interventions.total").value(2))
                .andExpect(jsonPath("$.interventions.delaiMoyenResolutionH").value(1.5))
                .andExpect(jsonPath("$.interventions.parTechnicien[0].nom").value("Tarek Technicien"))
                .andExpect(jsonPath("$.audience.moyenneSimultanee").value(14.0))
                .andExpect(jsonPath("$.audience.parVille[0].valeur").value(10.0))
                .andExpect(jsonPath("$.audience.parHeure", hasSize(24)))
                .andExpect(jsonPath("$.audience.parHeure[5].valeur").value(14.0));
    }

    @Test
    void filtresParVilleEtParType() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").param("ville", "tunis")
                        .with(jeton("admin", "ADMIN")))
                .andExpect(jsonPath("$.nombrePorteurs").value(1))
                .andExpect(jsonPath("$.alertes.total").value(1))
                .andExpect(jsonPath("$.energie.solaireKwh").value(0.0))
                .andExpect(jsonPath("$.disponibilite.tauxEcrans").doesNotExist())
                .andExpect(jsonPath("$.villes", hasSize(2)));
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").param("type", "a")
                        .with(jeton("admin", "ADMIN")))
                .andExpect(jsonPath("$.type").value("A"))
                .andExpect(jsonPath("$.commandes.total").value(2));
    }

    @Test
    void periodesEtErreurs() throws Exception {
        var direction = jeton("direction", "DIRECTION");
        mvc.perform(get("/api/rapports/indicateurs").with(direction))
                .andExpect(jsonPath("$.periode.code").value("SEPT_JOURS"))
                .andExpect(jsonPath("$.alertes.total").value(3))
                .andExpect(jsonPath("$.alertes.evolution", hasSize(7)));
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "PERSONNALISEE")
                        .param("debut", "2026-10-28").param("fin", "2026-10-28").with(direction))
                .andExpect(jsonPath("$.alertes.total").value(1))
                .andExpect(jsonPath("$.energie.solaireKwh").value(0.0));
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "PERSONNALISEE").with(direction))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Période personnalisée : dates de début et de fin obligatoires"));
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "HIER").with(direction)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/rapports/export").param("format", "docx").with(direction)).andExpect(status().isBadRequest());
    }

    @Test
    void lAncienFormatDuTopicAlertesEstPrisEnCompte() throws Exception {
        // premières versions du service Alertes : l'alerte seule, sans l'enveloppe {"type", "alerte"}
        ingestion.traiterAlerte("""
                {"id":40,"porteurCode":"TN-SOU-001","regleNom":"Écran éteint","metrique":"ECRAN_ACTIF","severite":"MAJEURE",
                 "statut":"OUVERTE","message":"Écran éteint","ouverteAt":"2026-10-30T09:30:00Z","acquitteeAt":null,"resolueAt":null}""");
        assertEquals("ECRAN_ACTIF", alertes.findById(40L).orElseThrow().getMetrique());
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").with(jeton("direction", "DIRECTION")))
                .andExpect(jsonPath("$.alertes.total").value(3))
                .andExpect(jsonPath("$.alertes.parFiliale.TPUB").value(2));
    }

    @Test
    void rejouerLesTopicsNeFaussePasLesChangementsDEtat() {
        JeuDeDonnees.charger(ingestion);
        assertEquals(2, statuts.count(), "un changement de statut rejoué n'est pas dupliqué");
        assertEquals(1, parc.count());
        assertEquals(3, alertes.count());
        assertEquals("RESOLUE", alertes.findById(1L).orElseThrow().getStatut(), "un message en retard ne fait pas reculer");
        assertEquals(4, commandes.count());
    }
}
