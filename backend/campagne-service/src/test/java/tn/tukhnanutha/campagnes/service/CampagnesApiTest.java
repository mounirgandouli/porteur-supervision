package tn.tukhnanutha.campagnes.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.tukhnanutha.campagnes.depot.AnnonceurRepository;
import tn.tukhnanutha.campagnes.depot.CampagneRepository;
import tn.tukhnanutha.campagnes.depot.VisuelRepository;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.domaine.TypePorteur;
import tn.tukhnanutha.campagnes.parc.RegistreParcMemoire;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Cycle de vie des annonceurs et campagnes, conflits, visuel, et droits par rôle (401/403/2xx). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestCampagnes.class)
class CampagnesApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RegistreParcMemoire registre;
    @Autowired CampagneRepository campagnes;
    @Autowired AnnonceurRepository annonceurs;
    @Autowired VisuelRepository visuels;
    @Autowired CampagneService service;
    @Autowired HorlogeReglable horloge;

    static JwtRequestPostProcessor jeton(String login, String role, String filiale) {
        return jwt().jwt(j -> {
                    j.subject(login).tokenValue("jeton-" + login).claim("preferred_username", login);
                    if (filiale != null) {
                        j.claim("filiale", filiale);
                    }
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    static final JwtRequestPostProcessor ADMIN = jeton("admin", "ADMIN", null);
    static final JwtRequestPostProcessor TPUB = jeton("resp.tpub", "RESPONSABLE_FILIALE", "TPUB");
    static final JwtRequestPostProcessor OPERATEUR = jeton("operateur", "OPERATEUR", null);
    static final JwtRequestPostProcessor DIRECTION = jeton("direction", "DIRECTION", null);
    static final JwtRequestPostProcessor AEROLINK = jeton("resp.aerolink", "RESPONSABLE_FILIALE", "AEROLINK");
    static final JwtRequestPostProcessor TECHNICIEN = jeton("technicien", "TECHNICIEN", null);

    long annonceurId;

    @BeforeEach
    void preparer() throws Exception {
        campagnes.deleteAll();
        visuels.deleteAll();
        annonceurs.deleteAll();
        horloge.regler(ConfigTestCampagnes.DEPART);
        registre.vider();
        registre.enregistrer(new EcranParc("TN-TUN-001", "Tunis", TypePorteur.A, "EN_SERVICE"));
        registre.enregistrer(new EcranParc("TN-TUN-002", "Tunis", TypePorteur.B, "EN_SERVICE"));
        registre.enregistrer(new EcranParc("TN-SFX-001", "Sfax", TypePorteur.C, "EN_SERVICE"));
        registre.enregistrer(new EcranParc("TN-SOU-004", "Sousse", TypePorteur.D, "EN_SERVICE"));
        annonceurId = creerAnnonceur("Délice SA");
    }

    long creerAnnonceur(String nom) throws Exception {
        String corps = json.writeValueAsString(Map.of("nom", nom, "contactNom", "Sami Ben Ali",
                "contactCourriel", "sami@delice.tn", "secteur", "RESTAURATION"));
        String r = mvc.perform(post("/api/annonceurs").with(TPUB).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("id").asLong();
    }

    String demande(String titre, String debut, String fin, String creneauDebut, String creneauFin, String... villes)
            throws Exception {
        return json.writeValueAsString(Map.of("annonceurId", annonceurId, "titre", titre, "dateDebut", debut,
                "dateFin", fin, "creneaux", new Object[]{Map.of("debut", creneauDebut, "fin", creneauFin)},
                "villes", villes, "types", new String[0], "porteurs", new String[0]));
    }

    long creerCampagne(String titre, String creneauDebut, String creneauFin, String... villes) throws Exception {
        String r = mvc.perform(post("/api/campagnes").with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content(demande(titre, "2026-11-12", "2026-11-20", creneauDebut, creneauFin, villes)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.statut").value("BROUILLON"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("id").asLong();
    }

    static byte[] png(int l, int h) throws Exception {
        BufferedImage img = new BufferedImage(l, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, "png", o);
        return o.toByteArray();
    }

    ResultActions televerser(long id, String nom, byte[] octets) throws Exception {
        return mvc.perform(multipart("/api/campagnes/" + id + "/visuel")
                .file(new MockMultipartFile("fichier", nom, "image/png", octets)).with(TPUB));
    }

    long campagnePrete(String titre, String d, String f, String... villes) throws Exception {
        long id = creerCampagne(titre, d, f, villes);
        televerser(id, "affiche.png", png(800, 450)).andExpect(status().isOk()).andExpect(jsonPath("$.avecVisuel").value(true));
        return id;
    }

    @Test
    void annonceursCreationDoublonEtModification() throws Exception {
        mvc.perform(post("/api/annonceurs").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("nom", "délice sa", "contactNom", "X",
                                "contactTelephone", "+216 71 000 000", "secteur", "AUTRE"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("déjà")));
        mvc.perform(post("/api/annonceurs").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("nom", "Sans contact", "contactNom", "X", "secteur", "AUTRE"))))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/annonceurs/" + annonceurId).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("nom", "Délice SA", "contactNom", "Nouveau contact",
                                "contactCourriel", "n@delice.tn", "secteur", "COMMERCE", "actif", false))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.actif").value(false))
                .andExpect(jsonPath("$.secteurLibelle").value("Commerce"));
        mvc.perform(post("/api/campagnes").with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content(demande("Soldes", "2026-11-12", "2026-11-20", "18:00", "20:00", "Tunis")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("désactivé")));
    }

    @Test
    void lAdminCreeValideSuspendEtReprendUneCampagneCommeLeResponsableTpub() throws Exception {
        String r = mvc.perform(post("/api/campagnes").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content(demande("Campagne de l'admin", "2026-11-12", "2026-11-20", "18:00", "20:00", "Tunis")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(r).get("id").asLong();
        mvc.perform(multipart("/api/campagnes/" + id + "/visuel")
                .file(new MockMultipartFile("fichier", "a.png", "image/png", png(800, 450))).with(ADMIN)).andExpect(status().isOk());
        mvc.perform(post("/api/campagnes/" + id + "/validation").with(ADMIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("PLANIFIEE"));
        mvc.perform(post("/api/campagnes/" + id + "/suspension").with(ADMIN)).andExpect(jsonPath("$.statut").value("SUSPENDUE"));
        mvc.perform(post("/api/campagnes/" + id + "/reprise").with(ADMIN)).andExpect(status().isOk());
    }

    @Test
    void cycleCompletBrouillonValidationEtListeFigee() throws Exception {
        long id = campagnePrete("Soldes d'hiver", "18:00", "20:00", "Tunis");
        // aperçu : 2 écrans de Tunis, pas de conflit
        mvc.perform(post("/api/campagnes/" + id + "/verification").with(TPUB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ecrans.length()").value(2))
                .andExpect(jsonPath("$.conflits.length()").value(0));
        mvc.perform(post("/api/campagnes/" + id + "/validation").with(TPUB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("PLANIFIEE"))
                .andExpect(jsonPath("$.statutLibelle").value("Planifiée"))
                .andExpect(jsonPath("$.ecrans[0]").value("TN-TUN-001")).andExpect(jsonPath("$.ecrans[1]").value("TN-TUN-002"));

        // un Porteur ajouté ensuite à Tunis n'entre pas dans la campagne
        registre.enregistrer(new EcranParc("TN-TUN-003", "Tunis", TypePorteur.A, "EN_SERVICE"));
        mvc.perform(get("/api/campagnes/" + id).with(OPERATEUR))
                .andExpect(jsonPath("$.ecrans.length()").value(2));

        // plus modifiable ; retour en brouillon puis nouvelle validation => 3 écrans
        mvc.perform(put("/api/campagnes/" + id).with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content(demande("Autre titre", "2026-11-12", "2026-11-20", "18:00", "20:00", "Tunis")))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/campagnes/" + id + "/brouillon").with(TPUB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("BROUILLON"))
                .andExpect(jsonPath("$.ecrans.length()").value(0));
        mvc.perform(post("/api/campagnes/" + id + "/validation").with(TPUB))
                .andExpect(jsonPath("$.ecrans.length()").value(3));

        // passage automatique à la date de début
        horloge.regler(java.time.Instant.parse("2026-11-12T08:00:00Z"));
        assertThat(service.synchroniserDates()).isEqualTo(1);
        mvc.perform(get("/api/campagnes").with(DIRECTION).param("statut", "EN_COURS"))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].annonceurNom").value("Délice SA"));
        mvc.perform(post("/api/campagnes/" + id + "/suspension").with(TPUB)).andExpect(jsonPath("$.statut").value("SUSPENDUE"));
        mvc.perform(post("/api/campagnes/" + id + "/reprise").with(TPUB)).andExpect(jsonPath("$.statut").value("EN_COURS"));
        mvc.perform(patch("/api/campagnes/" + id + "/fin").with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateFin\":\"2026-11-30\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dateFin").value("2026-11-30"));
        mvc.perform(delete("/api/campagnes/" + id).with(TPUB)).andExpect(status().isConflict());
    }

    @Test
    void validationSansVisuelOuSansEcranEstRefusee() throws Exception {
        long id = creerCampagne("Sans visuel", "18:00", "20:00", "Tunis");
        mvc.perform(post("/api/campagnes/" + id + "/validation").with(TPUB))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("visuel")));
        long vide = campagnePrete("Ville vide", "18:00", "20:00", "Bizerte");
        mvc.perform(post("/api/campagnes/" + vide + "/validation").with(TPUB))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Aucun écran")));
    }

    @Test
    void conflitSignaleAvantValidationAvecLesEcransConcernes() throws Exception {
        long a = campagnePrete("Première", "18:00", "20:00", "Tunis");
        mvc.perform(post("/api/campagnes/" + a + "/validation").with(TPUB)).andExpect(status().isOk());

        long b = campagnePrete("Seconde", "19:00", "21:00", "Tunis", "Sfax");
        mvc.perform(post("/api/campagnes/" + b + "/verification").with(TPUB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ecrans.length()").value(3))
                .andExpect(jsonPath("$.conflits.length()").value(1))
                .andExpect(jsonPath("$.conflits[0].titre").value("Première"))
                .andExpect(jsonPath("$.conflits[0].ecrans.length()").value(2))
                .andExpect(jsonPath("$.conflits[0].ecrans[0]").value("TN-TUN-001"));
        mvc.perform(post("/api/campagnes/" + b + "/validation").with(TPUB))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.conflits[0].campagneId").value(a))
                .andExpect(jsonPath("$.conflits[0].ecrans[1]").value("TN-TUN-002"))
                .andExpect(jsonPath("$.conflits[0].creneaux[0]").value("19:00–21:00 / 18:00–20:00"));
        mvc.perform(get("/api/campagnes/" + b).with(TPUB)).andExpect(jsonPath("$.statut").value("BROUILLON"));

        // créneau contigu : plus de conflit
        mvc.perform(put("/api/campagnes/" + b).with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content(demande("Seconde", "2026-11-12", "2026-11-20", "20:00", "22:00", "Tunis", "Sfax")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/campagnes/" + b + "/validation").with(TPUB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statut").value("PLANIFIEE"));
    }

    @Test
    void visuelControleStockeEtRelu() throws Exception {
        long id = creerCampagne("Visuel", "18:00", "20:00", "Tunis");
        televerser(id, "texte.png", "pas une image".getBytes()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("PNG ou JPEG")));
        televerser(id, "petit.png", png(300, 200)).andExpect(status().isBadRequest());
        televerser(id, "../../etc/passwd.png", png(800, 450)).andExpect(status().isOk())
                .andExpect(jsonPath("$.visuel.typeMime").value("image/png"))
                .andExpect(jsonPath("$.visuel.largeur").value(800))
                .andExpect(jsonPath("$.visuel.nomOrigine").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("/"))));
        byte[] lu = mvc.perform(get("/api/campagnes/" + id + "/visuel").with(OPERATEUR))
                .andExpect(status().isOk()).andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType("image/png")).andReturn().getResponse().getContentAsByteArray();
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(lu)).getWidth()).isEqualTo(800);
        mvc.perform(multipart("/api/campagnes/" + id + "/visuel").with(TPUB)).andExpect(status().isBadRequest());
        // un brouillon jamais validé se supprime, visuel compris
        mvc.perform(delete("/api/campagnes/" + id).with(TPUB)).andExpect(status().isNoContent());
        mvc.perform(get("/api/campagnes/" + id).with(TPUB)).andExpect(status().isNotFound());
    }

    @Test
    void donneesInvalidesRenvoientDesMessagesLisibles() throws Exception {
        mvc.perform(post("/api/campagnes").with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content(demande("Soldes", "2026-11-12", "2026-11-20", "18h", "20h", "Tunis")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Les heures d'un créneau s'écrivent HH:mm"));
        mvc.perform(post("/api/campagnes").with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content(demande("Soldes", "2026-11-01", "2026-11-20", "18:00", "20:00", "Tunis")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("La date de début ne peut pas être passée"));
        mvc.perform(post("/api/campagnes").with(TPUB).contentType(MediaType.APPLICATION_JSON)
                        .content(demande("Soldes", "2026-11-12", "2026-11-20", "18:00", "20:00")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("ciblage")));
        mvc.perform(post("/api/campagnes").with(TPUB).contentType(MediaType.APPLICATION_JSON).content("{pas du json"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/campagnes").with(TPUB).param("statut", "BIZARRE")).andExpect(status().isBadRequest());
    }

    @Test
    void ecransDUnCiblageExcluentLeTypeD() throws Exception {
        mvc.perform(get("/api/campagnes/ecrans").with(TPUB).param("villes", "Sousse"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ecrans.length()").value(0));
        mvc.perform(get("/api/campagnes/ecrans").with(TPUB).param("types", "A", "C"))
                .andExpect(jsonPath("$.ecrans.length()").value(2));
        mvc.perform(get("/api/campagnes/ecrans").with(TPUB).param("types", "D")).andExpect(status().isBadRequest());
    }

    // --- Droits par rôle ---

    @Test
    void droitsParRole() throws Exception {
        long id = creerCampagne("Droits", "18:00", "20:00", "Tunis");
        String corps = demande("Droits 2", "2026-11-12", "2026-11-20", "08:00", "10:00", "Tunis");

        // sans jeton : 401
        mvc.perform(get("/api/campagnes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/campagnes").contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isUnauthorized());

        // lecture : ADMIN, TPUB, OPERATEUR, DIRECTION
        for (JwtRequestPostProcessor lecteur : new JwtRequestPostProcessor[]{ADMIN, TPUB, OPERATEUR, DIRECTION}) {
            mvc.perform(get("/api/campagnes").with(lecteur)).andExpect(status().isOk());
            mvc.perform(get("/api/campagnes/" + id).with(lecteur)).andExpect(status().isOk());
            mvc.perform(get("/api/annonceurs").with(lecteur)).andExpect(status().isOk());
        }
        // écriture : ADMIN et TPUB seulement
        for (JwtRequestPostProcessor lecteurSeul : new JwtRequestPostProcessor[]{OPERATEUR, DIRECTION}) {
            mvc.perform(post("/api/campagnes").with(lecteurSeul).contentType(MediaType.APPLICATION_JSON).content(corps))
                    .andExpect(status().isForbidden());
            mvc.perform(put("/api/campagnes/" + id).with(lecteurSeul).contentType(MediaType.APPLICATION_JSON).content(corps))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/campagnes/" + id + "/validation").with(lecteurSeul)).andExpect(status().isForbidden());
            mvc.perform(delete("/api/campagnes/" + id).with(lecteurSeul)).andExpect(status().isForbidden());
            mvc.perform(post("/api/annonceurs").with(lecteurSeul).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/campagnes/ecrans").with(lecteurSeul)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/campagnes").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isCreated());
        // autres responsables et technicien : aucun accès
        for (JwtRequestPostProcessor interdit : new JwtRequestPostProcessor[]{AEROLINK, TECHNICIEN,
                jeton("resp.sans", "RESPONSABLE_FILIALE", null)}) {
            mvc.perform(get("/api/campagnes").with(interdit)).andExpect(status().isForbidden());
            mvc.perform(get("/api/campagnes/" + id).with(interdit)).andExpect(status().isForbidden());
            mvc.perform(get("/api/campagnes/" + id + "/visuel").with(interdit)).andExpect(status().isForbidden());
            mvc.perform(get("/api/annonceurs").with(interdit)).andExpect(status().isForbidden());
            mvc.perform(post("/api/campagnes").with(interdit).contentType(MediaType.APPLICATION_JSON).content(corps))
                    .andExpect(status().isForbidden());
        }
        // route inconnue : refusée
        mvc.perform(get("/api/autre").with(ADMIN)).andExpect(status().isForbidden());
        JsonNode liste = json.readTree(mvc.perform(get("/api/campagnes").with(ADMIN)).andReturn().getResponse().getContentAsString());
        assertThat(liste).hasSize(2);
    }
}
