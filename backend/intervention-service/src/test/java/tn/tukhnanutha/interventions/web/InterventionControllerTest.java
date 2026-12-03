package tn.tukhnanutha.interventions.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.tukhnanutha.interventions.depot.InterventionRepository;
import tn.tukhnanutha.interventions.depot.EvenementEquipementRepository;
import tn.tukhnanutha.interventions.domaine.StatutParc;
import tn.tukhnanutha.interventions.kafka.EvenementParc;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.service.InterventionService;
import tn.tukhnanutha.interventions.service.RegistreParc;

import java.time.Duration;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.interventions.web.ConfigTestInterventions.jeton;

/** Cycle de vie par l'API, liens avec les alertes et les commandes, refus, événements Kafka. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestInterventions.class)
class InterventionControllerTest {

    @Autowired MockMvc mvc;
    @Autowired InterventionRepository depot;
    @Autowired EvenementEquipementRepository depotEquipements;
    @Autowired InterventionService service;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired Faux.Refs refs;
    @Autowired Faux.Publicateur publicateur;
    @Autowired ObjectMapper json;

    @BeforeEach
    void preparer() {
        depot.deleteAll();
        depotEquipements.deleteAll();
        registre.vider();
        refs.vider();
        publicateur.publiees.clear();
        horloge.regler(ConfigTestInterventions.DEPART);
        registre.enregistrer("TN-SOU-001", StatutParc.EN_SERVICE);
        registre.enregistrer("TN-SOU-002", StatutParc.EN_SERVICE);
        refs.techniciens.add(new Referentiels.Technicien("id-t", "technicien", "Tarek Technicien"));
        refs.alertes.put(41L, new Referentiels.AlerteLiee(41L, "TN-SOU-001", "BATTERIE_PCT", "Batterie faible : 15 %", "OUVERTE"));
        refs.alertes.put(43L, new Referentiels.AlerteLiee(43L, "TN-SOU-001", "BATTERIE_PCT", "Autonomie prévue 2,0 h, risque 80/100", "OUVERTE", "PREDICTION"));
        refs.commandes.put(7L, new Referentiels.CommandeLiee(7L, "TN-SOU-001", "REDEMARRER_COEUR", "ECHOUEE",
                "Redémarrage sans effet : batterie défectueuse"));
    }

    @Test
    void inventaireInitialEnregistreLaPieceEtRefuseLeDoublonOuLeRoleTechnicien() throws Exception {
        mvc.perform(post("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"porteurCode":"TN-SOU-001","domaine":"ECRAN","reference":"ECR-INIT-01","numeroSerie":"SERIE-INIT-01"}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.action").value("INSTALLATION_INITIALE"));

        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].referenceInstallee").value("ECR-INIT-01"))
                .andExpect(jsonPath("$[0].numeroSerieInstalle").value("SERIE-INIT-01"))
                .andExpect(jsonPath("$[0].signalements").value(0))
                .andExpect(jsonPath("$[0].historique[0].action").value("INSTALLATION_INITIALE"));

        mvc.perform(post("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"porteurCode":"TN-SOU-001","domaine":"ECRAN","reference":"AUTRE","numeroSerie":"AUTRE"}
                                """))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/interventions/equipements").with(jeton("technicien", "TECHNICIEN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"porteurCode":"TN-SOU-001","domaine":"ECRAN","reference":"AUTRE","numeroSerie":"AUTRE"}
                                """))
                .andExpect(status().isForbidden());
    }

    private ResultActions creer(String corps) throws Exception {
        return mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private long idDe(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private ResultActions action(long id, String verbe, String login, String role, String corps) throws Exception {
        return mvc.perform(post("/api/interventions/" + id + "/" + verbe).with(jeton(login, role))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private long creerControleEcran() throws Exception {
        return idDe(creer("""
                {"porteurCode":"TN-SOU-001","titre":"Contrôle écran","priorite":"NORMALE",
                 "technicien":"technicien","datePrevue":"2026-10-30","nature":"PREVENTIVE","domainesControle":["ECRAN"]}
                """).andExpect(status().isCreated()));
    }

    private void terminerControleEcran(long id, String resultat, String piece) throws Exception {
        action(id, "demarrer", "technicien", "TECHNICIEN", "").andExpect(status().isOk());
        String remplacement = piece == null ? "" : ",\"piecesRemplacees\":{\"ECRAN\":{" + piece + "}}";
        action(id, "terminer", "technicien", "TECHNICIEN",
                "{\"rapport\":\"Contrôle écran effectué sur site\",\"resultatsControle\":{\"ECRAN\":\""
                        + resultat + "\"}" + remplacement + "}").andExpect(status().isOk());
        horloge.avancer(Duration.ofMinutes(1));
    }

    private long creerControleReseau() throws Exception {
        return idDe(creer("""
                {"porteurCode":"TN-SOU-001","titre":"Contrôle réseau","priorite":"NORMALE",
                 "technicien":"technicien","datePrevue":"2026-10-30","nature":"PREVENTIVE","domainesControle":["RESEAU"]}
                """).andExpect(status().isCreated()));
    }

    private void terminerControleReseau(long id, String resultat) throws Exception {
        action(id, "demarrer", "technicien", "TECHNICIEN", "").andExpect(status().isOk());
        action(id, "terminer", "technicien", "TECHNICIEN",
                "{\"rapport\":\"Contrôle réseau effectué sur site\",\"resultatsControle\":{\"RESEAU\":\""
                        + resultat + "\"}}").andExpect(status().isOk());
        horloge.avancer(Duration.ofMinutes(1));
    }

    @Test
    void historiqueEquipementRecommandePuisTraceLeRemplacementEtReinitialiseLesDefauts() throws Exception {
        terminerControleEcran(creerControleEcran(), "A_SURVEILLER", null);
        terminerControleEcran(creerControleEcran(), "REPARATION_NECESSAIRE", null);
        terminerControleEcran(creerControleEcran(), "A_SURVEILLER", null);

        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].domaine").value("ECRAN"))
                .andExpect(jsonPath("$[0].signalements").value(3))
                .andExpect(jsonPath("$[0].remplacementRecommande").value(true))
                .andExpect(jsonPath("$[0].historique", org.hamcrest.Matchers.hasSize(3)))
                .andExpect(jsonPath("$[0].historique[0].resultat").value("A_SURVEILLER"));

        terminerControleEcran(creerControleEcran(), "REPARATION_NECESSAIRE",
                "\"reference\":\"ECR-TPOT-24\",\"numeroSerie\":\"SN-ECR-0042\"");

        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].referenceInstallee").value("ECR-TPOT-24"))
                .andExpect(jsonPath("$[0].numeroSerieInstalle").value("SN-ECR-0042"))
                .andExpect(jsonPath("$[0].signalements").value(0))
                .andExpect(jsonPath("$[0].remplacementRecommande").value(false))
                .andExpect(jsonPath("$[0].historique[0].referencePiece").value("ECR-TPOT-24"));
    }

    @Test
    void remplacementLieAttendUnControleConformeEtLaRecommandationSeRouvreSiLeDefautRevient() throws Exception {
        mvc.perform(post("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"porteurCode\":\"TN-SOU-001\",\"domaine\":\"ECRAN\",\"reference\":\"ECR-TEST\",\"numeroSerie\":\"SN-ECR-TEST\"}"))
                .andExpect(status().isCreated());
        terminerControleReseau(creerControleReseau(), "A_SURVEILLER");
        terminerControleReseau(creerControleReseau(), "REPARATION_NECESSAIRE");
        terminerControleReseau(creerControleReseau(), "A_SURVEILLER");

        long remplacement = idDe(creer("""
                {"porteurCode":"TN-SOU-001","titre":"Remplacer le réseau","priorite":"HAUTE",
                 "technicien":"technicien","datePrevue":"2026-10-30","nature":"PREVENTIVE",
                 "domainesControle":["RESEAU"],"remplacementPlanifie":true}
                """).andExpect(status().isCreated()));
        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].etatSuivi").value(hasItem("PLANIFIEE")))
                .andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].interventionSuiviId").value(hasItem((int) remplacement)));

        creer("""
                {"porteurCode":"TN-SOU-001","titre":"Doublon remplacement","priorite":"HAUTE",
                 "datePrevue":"2026-10-30","nature":"PREVENTIVE","domainesControle":["RESEAU"],
                 "remplacementPlanifie":true}
                """).andExpect(status().isConflict());

        action(remplacement, "demarrer", "technicien", "TECHNICIEN", "").andExpect(status().isOk());
        action(remplacement, "terminer", "technicien", "TECHNICIEN",
                "{\"rapport\":\"Routeur neuf installé et testé\",\"resultatsControle\":{\"RESEAU\":\"REPARATION_NECESSAIRE\"},\"piecesRemplacees\":{\"RESEAU\":{\"reference\":\"ROU-NEUF\",\"numeroSerie\":\"SN-ROU-NEUF\"}}}")
                .andExpect(status().isOk());
        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].etatSuivi").value(hasItem("A_VERIFIER")))
                .andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].referenceInstallee").value(hasItem("ROU-NEUF")));

        long controle = creerControleReseau();
        action(controle, "demarrer", "technicien", "TECHNICIEN", "").andExpect(status().isOk());
        action(controle, "terminer", "technicien", "TECHNICIEN",
                "{\"rapport\":\"Contrôle de suivi conforme\",\"resultatsControle\":{\"RESEAU\":\"CONFORME\"}}")
                .andExpect(status().isOk());
        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].etatSuivi").value(hasItem("RESOLUE")))
                .andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].remplacementRecommande").value(hasItem(false)))
                .andExpect(jsonPath("$[*].domaine", hasItem("ECRAN")));
        mvc.perform(get("/api/interventions/equipements").with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].domaine", hasItem("RESEAU")))
                .andExpect(jsonPath("$[*].domaine", hasItem("ECRAN")));

        long controleDefaut = creerControleReseau();
        action(controleDefaut, "demarrer", "technicien", "TECHNICIEN", "").andExpect(status().isOk());
        action(controleDefaut, "terminer", "technicien", "TECHNICIEN",
                "{\"rapport\":\"Défaut réseau de nouveau détecté\",\"resultatsControle\":{\"RESEAU\":\"A_SURVEILLER\"}}")
                .andExpect(status().isOk());
        mvc.perform(get("/api/interventions/equipements").param("porteur", "TN-SOU-001")
                        .with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].etatSuivi").value(hasItem("REOUVERTE")))
                .andExpect(jsonPath("$[?(@.domaine == 'RESEAU')].remplacementRecommande").value(hasItem(true)));
    }

    @Test
    void uneInterventionCreeeDepuisUnIncidentPorteSonIdentifiantSurLeTopic() throws Exception {
        var reponse = creer("""
                {"porteurCode": "tn-sou-001", "incidentId": 42, "titre": "Batterie défectueuse",
                 "priorite": "URGENTE", "technicien": "Technicien", "datePrevue": "2026-10-30"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.incidentId").value(42))
                .andExpect(jsonPath("$.alerteId").doesNotExist());
        long id = idDe(reponse);
        assertEquals(42L, publicateur.publiees.stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow().incidentId());
        mvc.perform(get("/api/interventions/" + id).with(jeton("operateur", "OPERATEUR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.incidentId").value(42));
    }

    @Test
    void unControlePreventifNePeutPasVenirDUnIncident() throws Exception {
        creer("""
                {"porteurCode": "tn-sou-001", "incidentId": 42, "titre": "Contrôle", "priorite": "NORMALE",
                 "datePrevue": "2026-10-30", "nature": "PREVENTIVE", "domainesControle": ["RESEAU"]}""")
                .andExpect(status().isConflict());
    }

    @Test
    void unControlePreventifPeutVenirDUneAlertePreventiveEtDeSonIncident() throws Exception {
        var reponse = creer("""
                {"porteurCode": "tn-sou-001", "alerteId": 43, "incidentId": 42, "titre": "Contrôle préventif", "priorite": "NORMALE",
                 "datePrevue": "2026-10-30", "nature": "PREVENTIVE", "domainesControle": ["ENERGIE"]}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nature").value("PREVENTIVE"))
                .andExpect(jsonPath("$.alerteId").value(43))
                .andExpect(jsonPath("$.incidentId").value(42))
                .andExpect(jsonPath("$.alerteMetrique").value("BATTERIE_PCT"));
        idDe(reponse);
    }

    @Test
    void unControlePreventifRefuseUneAlerteDeRegleOuUneCommande() throws Exception {
        creer("""
                {"porteurCode": "tn-sou-001", "alerteId": 41, "titre": "Contrôle", "priorite": "NORMALE",
                 "datePrevue": "2026-10-30", "nature": "PREVENTIVE", "domainesControle": ["ENERGIE"]}""")
                .andExpect(status().isConflict());
        creer("""
                {"porteurCode": "tn-sou-001", "alerteId": 43, "commandeId": 7, "titre": "Contrôle", "priorite": "NORMALE",
                 "datePrevue": "2026-10-30", "nature": "PREVENTIVE", "domainesControle": ["ENERGIE"]}""")
                .andExpect(status().isConflict());
    }

    @Test
    void cycleCompletDepuisUneCommandeEchoueeEtSonAlerte() throws Exception {
        var reponse = creer("""
                {"porteurCode": "tn-sou-001", "alerteId": 41, "commandeId": 7, "titre": "Batterie défectueuse",
                 "description": "REDEMARRER_COEUR échoué", "priorite": "URGENTE", "technicien": "Technicien",
                 "datePrevue": "2026-10-30"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.porteurCode").value("TN-SOU-001"))
                .andExpect(jsonPath("$.statut").value("PLANIFIEE"))
                .andExpect(jsonPath("$.alerteId").value(41))
                .andExpect(jsonPath("$.alerteMetrique").value("BATTERIE_PCT"))
                .andExpect(jsonPath("$.commandeId").value(7))
                .andExpect(jsonPath("$.technicien").value("technicien"))
                .andExpect(jsonPath("$.technicienNom").value("Tarek Technicien"))
                .andExpect(jsonPath("$.createur").value("operateur"));
        long id = idDe(reponse);
        reponse.andExpect(header().string("Location", "/api/interventions/" + id));
        assertEquals("jeton-operateur", refs.dernierJeton, "vérifications faites avec le jeton de l'utilisateur");

        horloge.avancer(Duration.ofMinutes(30));
        action(id, "demarrer", "technicien", "TECHNICIEN", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_COURS"))
                .andExpect(jsonPath("$.dateDebut").value("2026-10-30T10:30:00Z"));
        action(id, "terminer", "technicien", "TECHNICIEN", "{\"rapport\": \"ok\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("rapport d'intervention est obligatoire")));
        horloge.avancer(Duration.ofMinutes(45));
        action(id, "terminer", "technicien", "TECHNICIEN", "{\"rapport\": \"Module batterie remplacé, essais OK\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TERMINEE"))
                .andExpect(jsonPath("$.rapport").value("Module batterie remplacé, essais OK"))
                .andExpect(jsonPath("$.dateFin").value("2026-10-30T11:15:00Z"));

        assertEquals(List.of("PLANIFIEE", "EN_COURS", "TERMINEE"), publicateur.statuts(id),
                "chaque changement part sur le topic interventions");
    }

    @Test
    void assignerPuisReassignerTantQueRienNADemarre() throws Exception {
        refs.techniciens.add(new Referentiels.Technicien("id-t2", "autre.tech", "Amel Autre"));
        long id = idDe(creer("""
                {"porteurCode": "TN-SOU-002", "titre": "Contrôle", "priorite": "BASSE", "datePrevue": "2026-11-02"}"""));
        mvc.perform(get("/api/interventions/" + id).with(jeton("admin", "ADMIN"))).andExpect(jsonPath("$.technicien").doesNotExist());

        mvc.perform(put("/api/interventions/" + id + "/technicien").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"technicien\": \"technicien\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.technicien").value("technicien"));
        mvc.perform(put("/api/interventions/" + id + "/technicien").with(jeton("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"technicien\": \"autre.tech\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.technicienNom").value("Amel Autre"));
        mvc.perform(put("/api/interventions/" + id + "/technicien").with(jeton("admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"technicien\": \"operateur\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("operateur n'est pas un technicien actif"));
    }

    @Test
    void refusALaCreation() throws Exception {
        registre.enregistrer("TN-RET-001", StatutParc.RETIRE);
        String modele = """
                {"porteurCode": "%s", "alerteId": %s, "commandeId": %s, "titre": "T", "priorite": "NORMALE",
                 "datePrevue": "%s"}""";
        creer(modele.formatted("TN-RET-001", null, null, "2026-10-30")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Le Porteur TN-RET-001 est retiré du parc : pas d'intervention possible"));
        creer(modele.formatted("TN-INCONNU", null, null, "2026-10-30")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Porteur TN-INCONNU inconnu du parc"));
        creer(modele.formatted("TN-SOU-002", 41, null, "2026-10-30")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("L'alerte #41 concerne TN-SOU-001, pas TN-SOU-002"));
        creer(modele.formatted("TN-SOU-002", null, 7, "2026-10-30")).andExpect(status().isConflict());
        creer(modele.formatted("TN-SOU-001", 999, null, "2026-10-30")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Alerte #999 introuvable"));
        creer(modele.formatted("TN-SOU-001", null, null, "2026-10-29")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La date prévue ne peut pas être dans le passé"));
        creer("{\"porteurCode\": \"TN-SOU-001\", \"priorite\": \"NORMALE\", \"datePrevue\": \"2026-10-30\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Saisie invalide : Le titre est obligatoire"));
        creer("{\"porteurCode\": \"TN-SOU-001\", \"titre\": \"T\", \"priorite\": \"CRITIQUE\", \"datePrevue\": \"2026-10-30\"}")
                .andExpect(status().isBadRequest());
        assertEquals(0, depot.count());
    }

    @Test
    void unPorteurAbsentDuRegistreEstDemandeAuServiceParc() throws Exception {
        // le topic « parc » peut ne pas contenir l'historique des Porteurs anciens
        refs.porteurs.put("TN-GAB-001", new Referentiels.FicheParc("TN-GAB-001", StatutParc.EN_SERVICE));
        refs.porteurs.put("TN-GAB-009", new Referentiels.FicheParc("TN-GAB-009", StatutParc.RETIRE));
        creer("""
                {"porteurCode": "TN-GAB-001", "titre": "T", "priorite": "NORMALE", "datePrevue": "2026-10-30"}""")
                .andExpect(status().isCreated());
        assertEquals(StatutParc.EN_SERVICE, registre.statut("TN-GAB-001").orElseThrow(), "réponse gardée dans le registre");
        creer("""
                {"porteurCode": "TN-GAB-009", "titre": "T", "priorite": "NORMALE", "datePrevue": "2026-10-30"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Le Porteur TN-GAB-009 est retiré du parc : pas d'intervention possible"));
    }

    @Test
    void serviceUtilisateursIndisponible503() throws Exception {
        refs.indisponible = true;
        creer("""
                {"porteurCode": "TN-SOU-001", "titre": "T", "priorite": "NORMALE", "technicien": "technicien",
                 "datePrevue": "2026-10-30"}""").andExpect(status().isServiceUnavailable());
    }

    @Test
    void unTechnicienNAgitQueSurLesSiennes() throws Exception {
        refs.techniciens.add(new Referentiels.Technicien("id-t2", "autre.tech", "Amel Autre"));
        long id = idDe(creer("""
                {"porteurCode": "TN-SOU-001", "titre": "T", "priorite": "NORMALE", "technicien": "technicien",
                 "datePrevue": "2026-10-30"}"""));
        action(id, "demarrer", "autre.tech", "TECHNICIEN", "").andExpect(status().isNotFound());
        mvc.perform(get("/api/interventions/" + id).with(jeton("autre.tech", "TECHNICIEN"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/interventions").with(jeton("autre.tech", "TECHNICIEN"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/interventions").with(jeton("technicien", "TECHNICIEN"))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void annulationAvecMotif() throws Exception {
        long id = idDe(creer("""
                {"porteurCode": "TN-SOU-001", "titre": "T", "priorite": "NORMALE", "datePrevue": "2026-10-30"}"""));
        action(id, "annuler", "operateur", "OPERATEUR", "{\"motif\": \"Doublon\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ANNULEE"))
                .andExpect(jsonPath("$.motifAnnulation").value("Doublon"));
        action(id, "annuler", "operateur", "OPERATEUR", "{}").andExpect(status().isConflict());
    }

    @Test
    void unPorteurRetireVoitSesInterventionsOuvertesAnnulees() throws Exception {
        long ouverte = idDe(creer("""
                {"porteurCode": "TN-SOU-001", "titre": "T", "priorite": "NORMALE", "datePrevue": "2026-10-30"}"""));
        long autre = idDe(creer("""
                {"porteurCode": "TN-SOU-002", "titre": "T", "priorite": "NORMALE", "datePrevue": "2026-10-30"}"""));
        horloge.avancer(Duration.ofMinutes(1));
        service.appliquerEvenementParc(new EvenementParc("RETRAIT", "TN-SOU-001", horloge.instant(),
                new EvenementParc.Fiche("TN-SOU-001", StatutParc.RETIRE)));

        mvc.perform(get("/api/interventions/" + ouverte).with(jeton("admin", "ADMIN")))
                .andExpect(jsonPath("$.statut").value("ANNULEE"))
                .andExpect(jsonPath("$.motifAnnulation").value("Porteur retiré du parc"));
        mvc.perform(get("/api/interventions/" + autre).with(jeton("admin", "ADMIN"))).andExpect(jsonPath("$.statut").value("PLANIFIEE"));
        assertEquals(List.of("PLANIFIEE", "ANNULEE"), publicateur.statuts(ouverte));

        // relecture du topic au démarrage : un ancien retrait n'annule pas une intervention plus récente
        registre.enregistrer("TN-SOU-001", StatutParc.EN_SERVICE);
        long recente = idDe(creer("""
                {"porteurCode": "TN-SOU-001", "titre": "T", "priorite": "NORMALE", "datePrevue": "2026-10-30"}"""));
        service.appliquerEvenementParc(new EvenementParc("RETRAIT", "TN-SOU-001", ConfigTestInterventions.DEPART,
                new EvenementParc.Fiche("TN-SOU-001", StatutParc.RETIRE)));
        mvc.perform(get("/api/interventions/" + recente).with(jeton("admin", "ADMIN"))).andExpect(jsonPath("$.statut").value("PLANIFIEE"));
    }

    @Test
    void listeFiltreeEtTriee() throws Exception {
        creer("""
                {"porteurCode": "TN-SOU-001", "titre": "A", "priorite": "BASSE", "datePrevue": "2026-10-30"}""");
        horloge.avancer(Duration.ofSeconds(5));
        long urgente = idDe(creer("""
                {"porteurCode": "TN-SOU-002", "titre": "B", "priorite": "URGENTE", "technicien": "technicien",
                 "datePrevue": "2026-10-30"}"""));
        var admin = jeton("admin", "ADMIN");
        mvc.perform(get("/api/interventions").with(admin)).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(urgente));
        mvc.perform(get("/api/interventions").param("priorite", "URGENTE").with(admin)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/interventions").param("technicien", "technicien").with(admin)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/interventions").param("statut", "TERMINEE").with(admin)).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/interventions").param("porteur", "tn-sou-001").with(admin)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/interventions/424242").with(admin)).andExpect(status().isNotFound());
    }
}
