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
import tn.tukhnanutha.interventions.depot.EvenementEquipementRepository;
import tn.tukhnanutha.interventions.depot.InterventionRepository;
import tn.tukhnanutha.interventions.depot.MouvementStockRepository;
import tn.tukhnanutha.interventions.depot.PieceRepository;
import tn.tukhnanutha.interventions.domaine.Piece;
import tn.tukhnanutha.interventions.domaine.StatutParc;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.service.RegistreParc;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static tn.tukhnanutha.interventions.web.ConfigTestInterventions.jeton;

/** Stock des pièces : décompte à la fin d'une intervention, refus 409, historique, réapprovisionnement et rôles. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestInterventions.class)
class StockApiTest {

    @Autowired MockMvc mvc;
    @Autowired InterventionRepository interventions;
    @Autowired EvenementEquipementRepository equipements;
    @Autowired PieceRepository pieces;
    @Autowired MouvementStockRepository mouvements;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired Faux.Refs refs;
    @Autowired Faux.Publicateur publicateur;
    @Autowired ObjectMapper json;

    @BeforeEach
    void preparer() {
        interventions.deleteAll();
        equipements.deleteAll();
        mouvements.deleteAll();
        pieces.deleteAll();
        registre.vider();
        refs.vider();
        publicateur.publiees.clear();
        horloge.regler(ConfigTestInterventions.DEPART);
        registre.enregistrer("TN-SOU-001", StatutParc.EN_SERVICE);
        refs.techniciens.add(new Referentiels.Technicien("id-t", "technicien", "Tarek Technicien"));
        pieces.save(new Piece("BATTERIE", "Batterie", 3, 2));
        pieces.save(new Piece("ECRAN", "Écran", 4, 2));
    }

    private long interventionEnCours() throws Exception {
        var creation = mvc.perform(post("/api/interventions").with(jeton("operateur", "OPERATEUR"))
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"porteurCode":"TN-SOU-001","titre":"Remplacement batterie","priorite":"HAUTE",
                         "technicien":"technicien","datePrevue":"2026-10-30"}
                        """)).andExpect(status().isCreated());
        long id = json.readTree(creation.andReturn().getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(post("/api/interventions/" + id + "/demarrer").with(jeton("technicien", "TECHNICIEN")))
                .andExpect(status().isOk());
        return id;
    }

    private ResultActions terminer(long id, String pieces) throws Exception {
        String corps = "{\"rapport\":\"Batterie remplacée, charge revenue à 80 %, Porteur remis en service\""
                + (pieces == null ? "" : ",\"piecesUtilisees\":" + pieces) + "}";
        return mvc.perform(post("/api/interventions/" + id + "/terminer").with(jeton("technicien", "TECHNICIEN"))
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private int quantite(String reference) {
        return pieces.findById(reference).orElseThrow().getQuantite();
    }

    @Test
    void terminerAvecUneBatterieFaitBaisserLeStockEtJournalise() throws Exception {
        long id = interventionEnCours();
        terminer(id, "[{\"reference\":\"BATTERIE\",\"quantite\":1}]").andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TERMINEE"));
        assertEquals(2, quantite("BATTERIE"));
        assertEquals(4, quantite("ECRAN"));
        mvc.perform(get("/api/interventions/stock/mouvements").with(jeton("direction", "DIRECTION")))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].pieceReference").value("BATTERIE"))
                .andExpect(jsonPath("$[0].quantite").value(-1))
                .andExpect(jsonPath("$[0].type").value("SORTIE_INTERVENTION"))
                .andExpect(jsonPath("$[0].interventionId").value(id))
                .andExpect(jsonPath("$[0].auteur").value("technicien"))
                .andExpect(jsonPath("$[0].date").exists());
        // la batterie est maintenant au seuil : badge « Stock bas »
        mvc.perform(get("/api/interventions/stock").with(jeton("operateur", "OPERATEUR")))
                .andExpect(jsonPath("$[?(@.reference=='BATTERIE')].stockBas").value(true))
                .andExpect(jsonPath("$[?(@.reference=='ECRAN')].stockBas").value(false));
    }

    @Test
    void lesLignesDeLaMemeReferenceSontAdditionneesEtLeMessageKafkaNeChangePas() throws Exception {
        long id = interventionEnCours();
        terminer(id, "[{\"reference\":\"batterie\",\"quantite\":1},{\"reference\":\"BATTERIE\",\"quantite\":1},"
                + "{\"reference\":\"ECRAN\",\"quantite\":1}]").andExpect(status().isOk());
        assertEquals(1, quantite("BATTERIE"));
        assertEquals(3, quantite("ECRAN"));
        assertEquals(2, mouvements.count());
        // l'événement publié est l'InterventionDto d'avant : aucun champ de stock
        var publiee = publicateur.publiees.get(publicateur.publiees.size() - 1);
        assertTrue(json.valueToTree(publiee).fieldNames().hasNext());
        assertTrue(!json.valueToTree(publiee).has("piecesUtilisees") && !json.valueToTree(publiee).has("stock"));
    }

    @Test
    void stockInsuffisantRefuseLaFinSansRienEnregistrer() throws Exception {
        long id = interventionEnCours();
        terminer(id, "[{\"reference\":\"ECRAN\",\"quantite\":1},{\"reference\":\"BATTERIE\",\"quantite\":4}]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Stock insuffisant")));
        assertEquals(3, quantite("BATTERIE"));
        assertEquals(4, quantite("ECRAN"));  // la sortie de l'écran, faite avant, est annulée aussi
        assertEquals(0, mouvements.count());
        mvc.perform(get("/api/interventions/" + id).with(jeton("operateur", "OPERATEUR")))
                .andExpect(jsonPath("$.statut").value("EN_COURS"));
        terminer(id, "[{\"reference\":\"BATTERIE\",\"quantite\":3}]").andExpect(status().isOk());
        assertEquals(0, quantite("BATTERIE"));
    }

    @Test
    void pieceInconnueEstRefusee() throws Exception {
        long id = interventionEnCours();
        terminer(id, "[{\"reference\":\"TURBINE\",\"quantite\":1}]").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Pièce inconnue")));
        assertEquals(0, mouvements.count());
    }

    @Test
    void sansPieceLaFinResteSimpleCommeAvant() throws Exception {
        long id = interventionEnCours();
        terminer(id, null).andExpect(status().isOk());
        assertEquals(3, quantite("BATTERIE"));
        assertEquals(0, mouvements.count());
        long autre = interventionEnCours();
        terminer(autre, "[]").andExpect(status().isOk());
        assertEquals(0, mouvements.count());
    }

    @Test
    void quantiteInvalideEstUneErreurDeValidation() throws Exception {
        long id = interventionEnCours();
        terminer(id, "[{\"reference\":\"BATTERIE\",\"quantite\":0}]").andExpect(status().isBadRequest());
        terminer(id, "[{\"reference\":\"\",\"quantite\":1}]").andExpect(status().isBadRequest());
        assertEquals(3, quantite("BATTERIE"));
    }

    @Test
    void reapprovisionnerAjouteAuStockEtJournalise() throws Exception {
        mvc.perform(put("/api/interventions/stock/BATTERIE").with(jeton("operateur", "OPERATEUR"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantite\":5}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantite").value(8))
                .andExpect(jsonPath("$.stockBas").value(false));
        mvc.perform(get("/api/interventions/stock/mouvements").with(jeton("admin", "ADMIN")))
                .andExpect(jsonPath("$[0].quantite").value(5)).andExpect(jsonPath("$[0].type").value("REAPPROVISIONNEMENT"))
                .andExpect(jsonPath("$[0].auteur").value("operateur"));
        mvc.perform(put("/api/interventions/stock/BATTERIE").with(jeton("admin", "ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantite\":0}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/interventions/stock/TURBINE").with(jeton("admin", "ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantite\":1}")).andExpect(status().isConflict());
    }

    @Test
    void droitsParRole() throws Exception {
        for (String role : new String[]{"ADMIN", "OPERATEUR", "DIRECTION", "TECHNICIEN"}) {
            mvc.perform(get("/api/interventions/stock").with(jeton("u", role))).andExpect(status().isOk());
            mvc.perform(get("/api/interventions/stock/mouvements").with(jeton("u", role))).andExpect(status().isOk());
        }
        mvc.perform(get("/api/interventions/stock").with(jeton("resp", "RESPONSABLE_FILIALE", "TPUB"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/interventions/stock/mouvements").with(jeton("resp", "RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/interventions/stock")).andExpect(status().isUnauthorized());

        String corps = "{\"quantite\":1}";
        for (String role : new String[]{"ADMIN", "OPERATEUR"}) {
            mvc.perform(put("/api/interventions/stock/BATTERIE").with(jeton("u", role))
                    .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isOk());
        }
        for (String role : new String[]{"DIRECTION", "TECHNICIEN", "RESPONSABLE_FILIALE"}) {
            mvc.perform(put("/api/interventions/stock/BATTERIE").with(jeton("u", role, "TPUB"))
                    .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isForbidden());
        }
        // chemin direct du service : mêmes règles
        mvc.perform(get("/api/stock").with(jeton("u", "TECHNICIEN"))).andExpect(status().isOk());
        mvc.perform(get("/api/stock").with(jeton("u", "RESPONSABLE_FILIALE", "TPUB"))).andExpect(status().isForbidden());
    }
}
