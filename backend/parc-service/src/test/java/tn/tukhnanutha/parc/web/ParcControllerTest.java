package tn.tukhnanutha.parc.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.tukhnanutha.parc.depot.DeplacementRepository;
import tn.tukhnanutha.parc.depot.PorteurRepository;
import tn.tukhnanutha.parc.evenement.EvenementParc;
import tn.tukhnanutha.parc.evenement.TypeEvenementParc;
import tn.tukhnanutha.parc.service.ParcService;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ParcControllerTest {

    private static final Instant DEPART = Instant.parse("2026-10-29T12:00:00Z");
    private static final String URL = "/api/parc/porteurs";

    @TestConfiguration
    static class ConfigTest {
        @Bean
        @Primary
        HorlogeReglable horlogeTest() {
            return new HorlogeReglable(DEPART);
        }

        @Bean
        @Primary
        PublicateurMemoire publicateurTest() {
            return new PublicateurMemoire();
        }

        /** Ces tests portent sur le métier : jeton ADMIN par défaut (droits testés dans SecuriteParcTest). */
        @Bean
        MockMvcBuilderCustomizer jetonAdminParDefaut() {
            return b -> b.defaultRequest(get("/").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ParcService service;
    @Autowired PorteurRepository porteurs;
    @Autowired DeplacementRepository deplacements;
    @Autowired HorlogeReglable horloge;
    @Autowired PublicateurMemoire evenements;

    @BeforeEach
    void viderLaBase() {
        deplacements.deleteAll();
        porteurs.deleteAll();
        evenements.vider();
        horloge.regler(DEPART);
    }

    private ResultActions ajouter(String code, String type) throws Exception {
        return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"code": "%s", "type": "%s", "ville": "Sousse", "latitude": 35.82, "longitude": 10.63,
                 "dateMiseEnServicePrevue": "2026-11-15"}""".formatted(code, type)));
    }

    private ResultActions envoyer(String methode, String url, String corps) throws Exception {
        var requete = switch (methode) {
            case "POST" -> post(url);
            case "PUT" -> put(url);
            default -> throw new IllegalArgumentException(methode);
        };
        return mvc.perform(requete.contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    @Test
    void unPorteurAjouteEstPlanifieEtAnnonceSurKafka() throws Exception {
        ajouter("tn-sou-010", "B")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/parc/porteurs/TN-SOU-010")))
                .andExpect(jsonPath("$.code").value("TN-SOU-010"))
                .andExpect(jsonPath("$.statut").value("PLANIFIE"))
                .andExpect(jsonPath("$.supprimable").value(true));

        EvenementParc e = evenements.dernier();
        assertEquals(TypeEvenementParc.AJOUT, e.type());
        assertEquals("TN-SOU-010", e.porteurCode());
        assertEquals("parc-service", e.source());
        assertEquals(35.82, e.porteur().latitude());

        mvc.perform(get(URL)).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void unCodeDejaUtiliseEstRefuse() throws Exception {
        ajouter("TN-SOU-011", "A").andExpect(status().isCreated());
        ajouter("TN-SOU-011", "C")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Le code TN-SOU-011 est déjà utilisé"));
    }

    @Test
    void uneSaisieInvalideDonne400AvecLesMessages() throws Exception {
        envoyer("POST", URL, """
                {"code": "x", "type": "B", "ville": "", "latitude": 120, "longitude": 10.6,
                 "dateMiseEnServicePrevue": "2026-11-15"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("la latitude doit être entre -90 et 90")))
                .andExpect(jsonPath("$.detail", containsString("la ville est obligatoire")));

        envoyer("POST", URL, """
                {"code": "TN-SOU-012", "type": "Z", "ville": "Sousse", "latitude": 35, "longitude": 10,
                 "dateMiseEnServicePrevue": "2026-11-15"}""")
                .andExpect(status().isBadRequest());
        assertEquals(List.of(), evenements.types());
    }

    @Test
    void laModificationNeChangePasLeCode() throws Exception {
        ajouter("TN-SOU-013", "B");
        envoyer("PUT", URL + "/TN-SOU-013", """
                {"code": "AUTRE", "type": "A", "dateMiseEnServicePrevue": "2026-12-01"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("TN-SOU-013"))
                .andExpect(jsonPath("$.type").value("A"))
                .andExpect(jsonPath("$.dateMiseEnServicePrevue").value("2026-12-01"))
                .andExpect(jsonPath("$.ville").value("Sousse"));
        assertEquals(TypeEvenementParc.MODIFICATION, evenements.dernier().type());
    }

    @Test
    void laPositionDUnPorteurPlanifieSeCorrigeSansHistorique() throws Exception {
        ajouter("TN-SOU-021", "C");
        envoyer("PUT", URL + "/TN-SOU-021", """
                {"type": "C", "dateMiseEnServicePrevue": "2026-11-15",
                 "ville": "Monastir", "latitude": 35.76, "longitude": 10.81}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ville").value("Monastir"))
                .andExpect(jsonPath("$.latitude").value(35.76))
                .andExpect(jsonPath("$.statut").value("PLANIFIE"));

        mvc.perform(get(URL + "/TN-SOU-021/deplacements")).andExpect(jsonPath("$", hasSize(0)));
        EvenementParc e = evenements.dernier();
        assertEquals(TypeEvenementParc.MODIFICATION, e.type());
        assertEquals(10.81, e.porteur().longitude(), "le registre de la Télémétrie suit la correction");
    }

    @Test
    void laPositionDUnPorteurEnServiceNeSeCorrigePas() throws Exception {
        ajouter("TN-SOU-022", "C");
        service.enregistrerPremiereConnexion("TN-SOU-022", horloge.instant());
        evenements.vider();

        envoyer("PUT", URL + "/TN-SOU-022", """
                {"type": "A", "dateMiseEnServicePrevue": "2026-11-15",
                 "ville": "Monastir", "latitude": 35.76, "longitude": 10.81}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("utilisez un déplacement")));
        mvc.perform(get(URL + "/TN-SOU-022"))
                .andExpect(jsonPath("$.ville").value("Sousse"))
                .andExpect(jsonPath("$.type").value("C"));
        assertEquals(List.of(), evenements.types(), "rien n'est publié quand la modification est refusée");

        // renvoyer la position actuelle reste accepté
        envoyer("PUT", URL + "/TN-SOU-022", """
                {"type": "A", "dateMiseEnServicePrevue": "2026-11-15",
                 "ville": "Sousse", "latitude": 35.82, "longitude": 10.63}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("A"));
    }

    @Test
    void unePositionIncompleteEstRefusee() throws Exception {
        ajouter("TN-SOU-023", "C");
        envoyer("PUT", URL + "/TN-SOU-023", """
                {"type": "C", "dateMiseEnServicePrevue": "2026-11-15", "latitude": 35.76}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("se donnent ensemble")));
    }

    @Test
    void unDeplacementEstHistoriseDuPlusRecentAuPlusAncien() throws Exception {
        ajouter("TN-SOU-014", "C");
        envoyer("POST", URL + "/TN-SOU-014/deplacements", """
                {"ville": "Monastir", "latitude": 35.76, "longitude": 10.81, "motif": "Travaux de voirie"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ancienneVille").value("Sousse"));
        horloge.avancer(Duration.ofHours(1));
        envoyer("POST", URL + "/TN-SOU-014/deplacements", """
                {"ville": "Mahdia", "latitude": 35.50, "longitude": 11.06, "motif": "Nouvel emplacement"}""")
                .andExpect(status().isCreated());

        mvc.perform(get(URL + "/TN-SOU-014/deplacements"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].nouvelleVille").value("Mahdia"))
                .andExpect(jsonPath("$[0].ancienneVille").value("Monastir"))
                .andExpect(jsonPath("$[1].motif").value("Travaux de voirie"));
        mvc.perform(get(URL + "/TN-SOU-014")).andExpect(jsonPath("$.ville").value("Mahdia"));

        EvenementParc e = evenements.dernier();
        assertEquals(TypeEvenementParc.DEPLACEMENT, e.type());
        assertEquals("Nouvel emplacement", e.motif());
        assertEquals(11.06, e.porteur().longitude());
    }

    @Test
    void unDeplacementSansMotifEstRefuse() throws Exception {
        ajouter("TN-SOU-015", "C");
        envoyer("POST", URL + "/TN-SOU-015/deplacements", """
                {"ville": "Monastir", "latitude": 35.76, "longitude": 10.81, "motif": " "}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("motif")));
    }

    @Test
    void laPremiereConnexionPasseLePorteurEnServiceEtLAnnonce() throws Exception {
        ajouter("TN-SOU-016", "A");
        horloge.avancer(Duration.ofMinutes(5));
        Instant recueA = horloge.instant();

        service.enregistrerPremiereConnexion("TN-SOU-016", recueA);
        service.enregistrerPremiereConnexion("TN-SOU-016", recueA.plusSeconds(5));

        mvc.perform(get(URL + "/TN-SOU-016"))
                .andExpect(jsonPath("$.statut").value("EN_SERVICE"))
                .andExpect(jsonPath("$.miseEnServiceAt").value("2026-10-29T12:05:00Z"))
                .andExpect(jsonPath("$.supprimable").value(false));
        assertEquals(List.of(TypeEvenementParc.AJOUT, TypeEvenementParc.MISE_EN_SERVICE), evenements.types());
    }

    @Test
    void cycleMaintenance() throws Exception {
        ajouter("TN-SOU-017", "B");
        envoyer("POST", URL + "/TN-SOU-017/maintenance", """
                {"motif": "Remplacement de la batterie"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Seul un Porteur en service")));

        service.enregistrerPremiereConnexion("TN-SOU-017", horloge.instant());
        envoyer("POST", URL + "/TN-SOU-017/maintenance", """
                {"motif": "Remplacement de la batterie"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_MAINTENANCE"))
                .andExpect(jsonPath("$.motifMaintenance").value("Remplacement de la batterie"));
        assertEquals(TypeEvenementParc.MAINTENANCE_DEBUT, evenements.dernier().type());

        mvc.perform(delete(URL + "/TN-SOU-017/maintenance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("EN_SERVICE"));
        assertEquals(TypeEvenementParc.MAINTENANCE_FIN, evenements.dernier().type());
    }

    @Test
    void unPorteurRetireEstArchiveEtNePeutPlusChanger() throws Exception {
        ajouter("TN-SOU-018", "C");
        service.enregistrerPremiereConnexion("TN-SOU-018", horloge.instant());

        envoyer("POST", URL + "/TN-SOU-018/retrait", """
                {"motif": "Fin du contrat de concession"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RETIRE"))
                .andExpect(jsonPath("$.motifRetrait").value("Fin du contrat de concession"));
        assertEquals(TypeEvenementParc.RETRAIT, evenements.dernier().type());

        mvc.perform(get(URL)).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get(URL).param("inclureRetires", "true"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].statut").value("RETIRE"));

        envoyer("PUT", URL + "/TN-SOU-018", """
                {"type": "A", "dateMiseEnServicePrevue": "2026-12-01"}""")
                .andExpect(status().isConflict());
        mvc.perform(delete(URL + "/TN-SOU-018")).andExpect(status().isConflict());
        ajouter("TN-SOU-018", "A").andExpect(status().isConflict());
    }

    @Test
    void unPorteurPlanifieJamaisConnecteSeSupprimeDefinitivement() throws Exception {
        ajouter("TN-SOU-019", "D");
        envoyer("POST", URL + "/TN-SOU-019/deplacements", """
                {"ville": "Sousse", "latitude": 35.83, "longitude": 10.64, "motif": "Correction de saisie"}""");

        mvc.perform(delete(URL + "/TN-SOU-019")).andExpect(status().isNoContent());

        mvc.perform(get(URL + "/TN-SOU-019")).andExpect(status().isNotFound());
        assertEquals(0, deplacements.count());
        EvenementParc e = evenements.dernier();
        assertEquals(TypeEvenementParc.SUPPRESSION, e.type());
        assertNull(e.porteur());
    }

    @Test
    void unPorteurDejaConnecteNeSeSupprimePas() throws Exception {
        ajouter("TN-SOU-020", "D");
        service.enregistrerPremiereConnexion("TN-SOU-020", horloge.instant());

        mvc.perform(delete(URL + "/TN-SOU-020"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("retirez plutôt")));
    }

    @Test
    void unPorteurInconnuDonne404() throws Exception {
        mvc.perform(get(URL + "/INCONNU")).andExpect(status().isNotFound());
        mvc.perform(get(URL + "/INCONNU/deplacements")).andExpect(status().isNotFound());
    }

    @Test
    void laRepublicationAuDemarrageReecritLaFicheDeChaquePorteurSansEffetPourLesConsommateurs() throws Exception {
        ajouter("TN-REP-001", "A").andExpect(status().isCreated());
        ajouter("TN-REP-002", "C").andExpect(status().isCreated());
        evenements.vider();

        int n = new tn.tukhnanutha.parc.evenement.RepublicationParc(porteurs, evenements).republier();

        assertEquals(2, n);
        assertEquals(List.of(TypeEvenementParc.MODIFICATION, TypeEvenementParc.MODIFICATION), evenements.types());
        var dernier = evenements.dernier();
        assertEquals("TN-REP-002", dernier.porteurCode());
        assertEquals("C", dernier.porteur().type().name());
        // l'horodatage est celui de la dernière modification (pas l'heure du démarrage) : un rejeu est sans effet
        assertEquals(porteurs.findById("TN-REP-002").orElseThrow().getModifieAt(), dernier.horodatage());
    }
}
