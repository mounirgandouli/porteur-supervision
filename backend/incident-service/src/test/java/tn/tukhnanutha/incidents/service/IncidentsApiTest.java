package tn.tukhnanutha.incidents.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.StatutIntervention;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.kafka.AlerteRecue;
import tn.tukhnanutha.incidents.kafka.InterventionRecue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Droits par rôle (401/403/2xx), périmètres (404 hors périmètre), actions et délais SLA de l'API des incidents. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestIncidents.class)
class IncidentsApiTest {

    private static final AtomicLong SEQUENCE = new AtomicLong(5000);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IncidentService service;
    @Autowired IncidentRepository incidents;
    @Autowired HorlogeReglable horloge;
    @Autowired ConfigTestIncidents.PublicateurMemoire publicateur;
    @Autowired ServiceSla sla;

    /** Incident A : TN-SOU-001, batterie critique + écran majeur, intervention de « technicien ». Incident B : débit sur TN-SFX-001. */
    private long idA;
    private long idB;

    static JwtRequestPostProcessor jeton(String login, String role) {
        return jeton(login, role, null);
    }

    static JwtRequestPostProcessor jeton(String login, String role, String filiale) {
        return jwt().jwt(j -> {
                    j.subject(login).tokenValue("jeton-" + login).claim("preferred_username", login);
                    if (filiale != null) {
                        j.claim("filiale", filiale);
                    }
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @BeforeEach
    void preparer() {
        incidents.deleteAll();
        publicateur.publies.clear();
        horloge.regler(ConfigTestIncidents.DEPART);
        sla.initialiser();
        sla.modifier(tn.tukhnanutha.incidents.domaine.Priorite.CRITIQUE, new tn.tukhnanutha.incidents.domaine.DelaisSla(15, 240));

        service.traiterAlerte(alerte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE, "Batterie à 8 %"));
        idA = publicateur.dernier().id();
        service.traiterAlerte(alerte("TN-SOU-001", "ECRAN_ACTIF", Severite.MAJEURE, "Écran éteint"));
        service.traiterIntervention(new InterventionRecue(70L, "TN-SOU-001", idA, "technicien", StatutIntervention.PLANIFIEE, "operateur"));
        service.traiterAlerte(alerte("TN-SFX-001", "DEBIT_MBPS", Severite.MINEURE, "Débit faible"));
        idB = publicateur.dernier().id();
    }

    private AlerteRecue alerte(String porteur, String metrique, Severite severite, String message) {
        return new AlerteRecue(SEQUENCE.incrementAndGet(), porteur, "Règle " + metrique, metrique, severite,
                StatutAlerte.OUVERTE, message, horloge.instant(), null, TypeAlerte.REGLE);
    }

    private ResultActions appeler(MockHttpServletRequestBuilder requete, JwtRequestPostProcessor jeton) throws Exception {
        return mvc.perform(jeton == null ? requete : requete.with(jeton));
    }

    private List<Long> idsListes(JwtRequestPostProcessor jeton) throws Exception {
        String corps = appeler(get("/api/incidents"), jeton).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Long> ids = new ArrayList<>();
        for (JsonNode n : json.readTree(corps)) {
            ids.add(n.get("id").asLong());
        }
        return ids;
    }

    // ---------------------------------------------------------------- authentification et listes par rôle

    @Test
    void sansJetonOnEstRefuse() throws Exception {
        appeler(get("/api/incidents"), null).andExpect(status().isUnauthorized());
        appeler(post("/api/incidents/" + idA + "/acquittement"), null).andExpect(status().isUnauthorized());
    }

    @Test
    void lesRolesGlobauxEtTpotVoientTout() throws Exception {
        assertThat(idsListes(jeton("admin", "ADMIN"))).containsExactlyInAnyOrder(idA, idB);
        assertThat(idsListes(jeton("operateur", "OPERATEUR"))).containsExactlyInAnyOrder(idA, idB);
        assertThat(idsListes(jeton("direction", "DIRECTION"))).containsExactlyInAnyOrder(idA, idB);
        assertThat(idsListes(jeton("resp.tpot", "RESPONSABLE_FILIALE", "TPOT"))).containsExactlyInAnyOrder(idA, idB);
    }

    @Test
    void lesResponsablesDeFilialeVoientLesIncidentsDeLeurDomaine() throws Exception {
        assertThat(idsListes(jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB"))).containsExactly(idA);
        assertThat(idsListes(jeton("resp.sphair", "RESPONSABLE_FILIALE", "SPH_AIR"))).containsExactly(idA);
        assertThat(idsListes(jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK"))).containsExactly(idB);
        assertThat(idsListes(jeton("resp.tdc", "RESPONSABLE_FILIALE", "TDC"))).isEmpty();
        assertThat(idsListes(jeton("resp.sans", "RESPONSABLE_FILIALE", null))).isEmpty();
        assertThat(idsListes(jeton("resp.inconnu", "RESPONSABLE_FILIALE", "INCONNUE"))).isEmpty();
    }

    @Test
    void leTechnicienNeVoitQueLesIncidentsDeSesInterventions() throws Exception {
        assertThat(idsListes(jeton("technicien", "TECHNICIEN"))).containsExactly(idA);
        assertThat(idsListes(jeton("autre.technicien", "TECHNICIEN"))).isEmpty();
    }

    // ---------------------------------------------------------------- détail et périmètre

    @Test
    void horsPerimetreRepondDeuxCentQuatreCentQuatre() throws Exception {
        appeler(get("/api/incidents/" + idB), jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB")).andExpect(status().isNotFound());
        appeler(get("/api/incidents/" + idA), jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK")).andExpect(status().isNotFound());
        appeler(get("/api/incidents/" + idB), jeton("technicien", "TECHNICIEN")).andExpect(status().isNotFound());
        appeler(get("/api/incidents/999999"), jeton("admin", "ADMIN")).andExpect(status().isNotFound());
    }

    @Test
    void unResponsableNeLitQueLesAlertesDeSaFiliale() throws Exception {
        String corps = appeler(get("/api/incidents/" + idA), jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode i = json.readTree(corps);
        assertThat(i.get("alertes")).hasSize(1);
        assertThat(i.get("alertes").get(0).get("metrique").asText()).isEqualTo("ECRAN_ACTIF");
        assertThat(i.get("metriques")).hasSize(1);
        // aucun texte de l'alerte batterie, ni dans les alertes ni dans la chronologie
        assertThat(corps).doesNotContain("Batterie à 8 %");
        assertThat(i.get("evenements").toString()).doesNotContain("Batterie").doesNotContain("rattachée");
    }

    @Test
    void leTechnicienLitLesMotifsSansIdentifiantsDAlerte() throws Exception {
        String corps = appeler(get("/api/incidents/" + idA), jeton("technicien", "TECHNICIEN"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode i = json.readTree(corps);
        assertThat(i.get("alertes")).hasSize(2);
        for (JsonNode a : i.get("alertes")) {
            assertThat(a.get("alerteId").isNull()).isTrue();
            assertThat(a.get("message").asText()).isNotBlank();
        }
        assertThat(i.get("interventions")).hasSize(1);
    }

    @Test
    void leDetailExposeLeCompteAReboursEtLaChronologie() throws Exception {
        horloge.avancer(java.time.Duration.ofMinutes(5));
        appeler(get("/api/incidents/" + idA), jeton("operateur", "OPERATEUR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.numero").value(String.format("INC-%04d", idA)))
                .andExpect(jsonPath("$.priorite").value("CRITIQUE"))
                .andExpect(jsonPath("$.statut").value("EN_INTERVENTION"))
                .andExpect(jsonPath("$.restantAcquittementS").doesNotExist())
                .andExpect(jsonPath("$.restantResolutionS").value(4 * 3600 - 300))
                .andExpect(jsonPath("$.evenements.length()").value(4));
    }

    @Test
    void lesFiltresEtLesParametresInvalides() throws Exception {
        appeler(get("/api/incidents").param("porteur", "TN-SFX-001"), jeton("admin", "ADMIN"))
                .andExpect(jsonPath("$.length()").value(1));
        appeler(get("/api/incidents").param("priorite", "CRITIQUE"), jeton("admin", "ADMIN"))
                .andExpect(jsonPath("$.length()").value(1));
        appeler(get("/api/incidents").param("statut", "OUVERT"), jeton("admin", "ADMIN"))
                .andExpect(jsonPath("$.length()").value(1));
        appeler(get("/api/incidents").param("statut", "BIZARRE"), jeton("admin", "ADMIN")).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- actions

    @Test
    void seulsAdminEtOperateurAgissent() throws Exception {
        String corps = "{\"commentaire\":\"Batterie remplacée sur site\"}";
        for (JwtRequestPostProcessor interdit : List.of(jeton("technicien", "TECHNICIEN"), jeton("direction", "DIRECTION"),
                jeton("resp.tpot", "RESPONSABLE_FILIALE", "TPOT"))) {
            appeler(post("/api/incidents/" + idB + "/acquittement"), interdit).andExpect(status().isForbidden());
            appeler(post("/api/incidents/" + idB + "/resolution").contentType(MediaType.APPLICATION_JSON).content(corps), interdit)
                    .andExpect(status().isForbidden());
            appeler(post("/api/incidents/" + idB + "/commentaires").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"texte\":\"Note\"}"), interdit).andExpect(status().isForbidden());
        }
    }

    @Test
    void acquitterPuisResoudre() throws Exception {
        appeler(post("/api/incidents/" + idB + "/acquittement"), jeton("operateur", "OPERATEUR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACQUITTE"))
                .andExpect(jsonPath("$.acquittePar").value("operateur"))
                .andExpect(jsonPath("$.slaAcquittementRespecte").value(true));
        appeler(post("/api/incidents/" + idB + "/acquittement"), jeton("operateur", "OPERATEUR"))
                .andExpect(status().isConflict());
        appeler(post("/api/incidents/" + idB + "/resolution").contentType(MediaType.APPLICATION_JSON)
                .content("{\"commentaire\":\"court\"}"), jeton("admin", "ADMIN")).andExpect(status().isBadRequest());
        appeler(post("/api/incidents/" + idB + "/resolution").contentType(MediaType.APPLICATION_JSON)
                .content("{\"commentaire\":\"Débit rétabli après redémarrage\"}"), jeton("admin", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESOLU"))
                .andExpect(jsonPath("$.resoluPar").value("admin"));
        assertThat(publicateur.dernier().statut().name()).isEqualTo("RESOLU");
    }

    @Test
    void resoudreUnIncidentNonAcquitteEstRefuse() throws Exception {
        appeler(post("/api/incidents/" + idB + "/resolution").contentType(MediaType.APPLICATION_JSON)
                .content("{\"commentaire\":\"Débit rétabli après redémarrage\"}"), jeton("admin", "ADMIN"))
                .andExpect(status().isConflict());
    }

    @Test
    void agirSurUnIncidentInconnuRepondQuatreCentQuatre() throws Exception {
        appeler(post("/api/incidents/999999/acquittement"), jeton("admin", "ADMIN")).andExpect(status().isNotFound());
    }

    @Test
    void uneNoteAjouteUneLigneALaChronologie() throws Exception {
        appeler(post("/api/incidents/" + idB + "/commentaires").contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"Technicien prévenu par téléphone\"}"), jeton("operateur", "OPERATEUR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evenements[-1:].type").value("COMMENTAIRE"))
                .andExpect(jsonPath("$.evenements[-1:].auteur").value("operateur"));
        appeler(post("/api/incidents/" + idB + "/commentaires").contentType(MediaType.APPLICATION_JSON)
                .content("{\"texte\":\"  \"}"), jeton("operateur", "OPERATEUR")).andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- SLA et synthèse

    @Test
    void lesDelaisSlaSeLisentEtSeModifientParLAdminSeulement() throws Exception {
        appeler(get("/api/incidents/sla"), jeton("direction", "DIRECTION")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].priorite").value("CRITIQUE"))
                .andExpect(jsonPath("$[0].acquittementMinutes").value(15))
                .andExpect(jsonPath("$[3].priorite").value("BASSE"))
                .andExpect(jsonPath("$[3].resolutionMinutes").value(4320));
        appeler(get("/api/incidents/sla"), jeton("technicien", "TECHNICIEN")).andExpect(status().isForbidden());
        String corps = "{\"acquittementMinutes\":10,\"resolutionMinutes\":120}";
        appeler(put("/api/incidents/sla/CRITIQUE").contentType(MediaType.APPLICATION_JSON).content(corps),
                jeton("operateur", "OPERATEUR")).andExpect(status().isForbidden());
        appeler(put("/api/incidents/sla/CRITIQUE").contentType(MediaType.APPLICATION_JSON).content(corps),
                jeton("admin", "ADMIN")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].acquittementMinutes").value(10))
                .andExpect(jsonPath("$[0].resolutionMinutes").value(120));

        // un nouvel incident critique prend les nouveaux délais, les anciens gardent leurs échéances
        service.traiterAlerte(alerte("TN-SIL-001", "BATTERIE_PCT", Severite.CRITIQUE, "Batterie à 5 %"));
        Instant debut = horloge.instant();
        assertThat(publicateur.dernier().echeanceAcquittement()).isEqualTo(debut.plusSeconds(600));
        assertThat(publicateur.dernier().echeanceResolution()).isEqualTo(debut.plusSeconds(7200));
        appeler(get("/api/incidents/" + idA), jeton("admin", "ADMIN"))
                .andExpect(jsonPath("$.echeanceAcquittement").value(ConfigTestIncidents.DEPART.plusSeconds(900).toString()));
    }

    @Test
    void desDelaisInvalidesSontRefuses() throws Exception {
        for (String corps : List.of("{\"acquittementMinutes\":0,\"resolutionMinutes\":60}",
                "{\"acquittementMinutes\":60,\"resolutionMinutes\":60}",
                "{\"acquittementMinutes\":90,\"resolutionMinutes\":60}")) {
            appeler(put("/api/incidents/sla/HAUTE").contentType(MediaType.APPLICATION_JSON).content(corps), jeton("admin", "ADMIN"))
                    .andExpect(status().isBadRequest());
        }
        appeler(put("/api/incidents/sla/INCONNUE").contentType(MediaType.APPLICATION_JSON)
                .content("{\"acquittementMinutes\":10,\"resolutionMinutes\":60}"), jeton("admin", "ADMIN"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void laSyntheseCompteLesIncidentsDuPerimetre() throws Exception {
        horloge.avancer(java.time.Duration.ofHours(3)); // B (Moyenne, 2 h) est en retard d'acquittement
        appeler(get("/api/incidents/synthese"), jeton("operateur", "OPERATEUR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.actifs").value(2))
                .andExpect(jsonPath("$.aAcquitter").value(1))
                .andExpect(jsonPath("$.enRetard").value(1))
                .andExpect(jsonPath("$.actifsParPriorite.CRITIQUE").value(1))
                .andExpect(jsonPath("$.actifsParPriorite.MOYENNE").value(1));
        appeler(get("/api/incidents/synthese"), jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB"))
                .andExpect(jsonPath("$.actifs").value(1));
    }

    @Test
    void lesRoutesInconnuesSontRefusees() throws Exception {
        appeler(get("/api/autre"), jeton("admin", "ADMIN")).andExpect(status().isForbidden());
        appeler(post("/api/incidents"), jeton("admin", "ADMIN")).andExpect(status().isForbidden());
    }

    @Test
    void laResolutionGroupeeEstReserveeAuxOperateursEtDemandeUnCommentaire() throws Exception {
        // l'incident B (débit) voit son alerte se résoudre : sa résolution est proposée sans acquittement
        long alerteB = json.readTree(appeler(get("/api/incidents/" + idB), jeton("admin", "ADMIN")).andReturn()
                .getResponse().getContentAsString()).get("alertes").get(0).get("alerteId").asLong();
        service.traiterAlerte(new AlerteRecue(alerteB, "TN-SFX-001", "Règle DEBIT_MBPS", "DEBIT_MBPS", Severite.MINEURE,
                StatutAlerte.RESOLUE, "Débit faible", horloge.instant(), horloge.instant(), TypeAlerte.REGLE));
        String corps = "{\"commentaire\":\"recette : données de test\"}";

        for (String role : List.of("DIRECTION", "TECHNICIEN", "RESPONSABLE_FILIALE")) {
            appeler(get("/api/incidents/resolvables"), jeton("u", role, "TPOT")).andExpect(status().isForbidden());
            appeler(post("/api/incidents/resolution-groupee").contentType(MediaType.APPLICATION_JSON).content(corps),
                    jeton("u", role, "TPOT")).andExpect(status().isForbidden());
        }
        appeler(get("/api/incidents/resolvables"), jeton("operateur", "OPERATEUR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value(1));
        appeler(post("/api/incidents/resolution-groupee").contentType(MediaType.APPLICATION_JSON).content("{\"commentaire\":\"\"}"),
                jeton("operateur", "OPERATEUR")).andExpect(status().isBadRequest());
        appeler(post("/api/incidents/resolution-groupee").contentType(MediaType.APPLICATION_JSON).content(corps),
                jeton("admin", "ADMIN")).andExpect(status().isOk()).andExpect(jsonPath("$.resolus").value(1));
        appeler(get("/api/incidents/" + idB), jeton("admin", "ADMIN")).andExpect(jsonPath("$.statut").value("RESOLU"));
        appeler(get("/api/incidents/" + idA), jeton("admin", "ADMIN")).andExpect(jsonPath("$.statut").value("EN_INTERVENTION"));
    }
}
