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
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.rapports.web.JeuDeDonnees.jeton;

/**
 * Droits : ADMIN et DIRECTION voient tout ; un responsable seulement les sections de sa filiale
 * (TPUB : alertes écran, disponibilité des écrans, audience ; AEROLINK : alertes réseau, disponibilité réseau, audience ;
 * SPH_AIR et AXGEN : alertes batterie, énergie ; plus les interventions liées à leurs alertes) ; OPERATEUR et TECHNICIEN 403.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(JeuDeDonnees.class)
class SecuriteRapportsTest {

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
    void sansJetonOuSansDroit() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs")).andExpect(status().isUnauthorized());
        for (String r : new String[]{"OPERATEUR", "TECHNICIEN", "SIMULATEUR"}) {
            mvc.perform(get("/api/rapports/indicateurs").with(jeton(r.toLowerCase(), r))).andExpect(status().isForbidden());
            mvc.perform(get("/api/rapports/export").param("format", "pdf").with(jeton(r.toLowerCase(), r)))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/rapports/indicateurs").with(jeton("admin", "ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void tpubVoitSesAlertesEcranLaDisponibiliteDesEcransEtLAudience() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filiale").value("TPUB"))
                .andExpect(jsonPath("$.sections", contains("DISPONIBILITE_ECRANS", "ALERTES", "INTERVENTIONS", "INCIDENTS", "AUDIENCE")))
                .andExpect(jsonPath("$.alertes.total").value(1))
                .andExpect(jsonPath("$.alertes.parSeverite.MAJEURE").value(1))
                .andExpect(jsonPath("$.alertes.parFiliale.TPUB").value(1))
                .andExpect(jsonPath("$.alertes.parFiliale.SPH_AIR").doesNotExist())
                .andExpect(jsonPath("$.disponibilite.tauxEcrans").value(75.0))
                .andExpect(jsonPath("$.disponibilite.tauxEnService").doesNotExist())
                .andExpect(jsonPath("$.disponibilite.tauxReseau").doesNotExist())
                .andExpect(jsonPath("$.disponibilite.parPorteur[0].enService").doesNotExist())
                .andExpect(jsonPath("$.interventions.total").value(1))
                .andExpect(jsonPath("$.audience.moyenneSimultanee").value(14.0))
                .andExpect(jsonPath("$.energie").doesNotExist())
                .andExpect(jsonPath("$.commandes").doesNotExist());
    }

    @Test
    void aerolinkVoitLaDisponibiliteReseauEtLAudience() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK")))
                .andExpect(jsonPath("$.sections", contains("DISPONIBILITE_RESEAU", "ALERTES", "INTERVENTIONS", "INCIDENTS", "AUDIENCE")))
                .andExpect(jsonPath("$.alertes.total").value(0))
                .andExpect(jsonPath("$.disponibilite.tauxReseau").value(100.0))
                .andExpect(jsonPath("$.disponibilite.tauxEcrans").doesNotExist())
                .andExpect(jsonPath("$.interventions.total").value(0))
                .andExpect(jsonPath("$.energie").doesNotExist());
    }

    @Test
    void axgenVoitSesAlertesBatterieEtLEnergie() throws Exception {
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.axgen", "RESPONSABLE_FILIALE", "AXGEN")))
                .andExpect(jsonPath("$.sections", contains("ENERGIE", "ALERTES", "INTERVENTIONS", "INCIDENTS")))
                .andExpect(jsonPath("$.alertes.total").value(1))
                .andExpect(jsonPath("$.alertes.parSeverite.CRITIQUE").value(1))
                .andExpect(jsonPath("$.energie.eolienKwh").value(2.4))
                .andExpect(jsonPath("$.interventions.total").value(1))
                .andExpect(jsonPath("$.interventions.parTechnicien[0].technicien").value("(non assignée)"))
                .andExpect(jsonPath("$.disponibilite").doesNotExist())
                .andExpect(jsonPath("$.audience").doesNotExist());
    }

    @Test
    void uneInterventionSansAlerteNeRelevedAucuneFiliale() throws Exception {
        // créée depuis la fiche d'un Porteur : pas d'alerte liée, donc pas de métrique (a fait échouer le calcul)
        ingestion.traiterIntervention("""
                {"id":3,"porteurCode":"TN-SOU-001","alerteId":null,"alerteMetrique":null,"technicien":"technicien",
                 "technicienNom":"Tarek Technicien","statut":"PLANIFIEE","creeLe":"2026-10-30T11:30:00Z","dateFin":null}""");
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI")
                        .with(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interventions.total").value(1));
        mvc.perform(get("/api/rapports/indicateurs").param("periode", "AUJOURDHUI").with(jeton("direction", "DIRECTION")))
                .andExpect(jsonPath("$.interventions.total").value(3));
    }

    @Test
    void uneFilialeSansIndicateurOuUnResponsableSansFilialeNeVoitRien() throws Exception {
        for (String filiale : new String[]{"TDC", null, "INCONNUE"}) {
            mvc.perform(get("/api/rapports/indicateurs").with(jeton("resp", "RESPONSABLE_FILIALE", filiale)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sections", empty()))
                    .andExpect(jsonPath("$.alertes").doesNotExist());
        }
    }
}
