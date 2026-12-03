package tn.tukhnanutha.campagnes.diffusion;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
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
import tn.tukhnanutha.campagnes.depot.AnnonceurRepository;
import tn.tukhnanutha.campagnes.depot.CampagneRepository;
import tn.tukhnanutha.campagnes.depot.CommandeDiffusionRepository;
import tn.tukhnanutha.campagnes.depot.DiffusionCumulRepository;
import tn.tukhnanutha.campagnes.depot.InterruptionRepository;
import tn.tukhnanutha.campagnes.depot.VisuelRepository;
import tn.tukhnanutha.campagnes.domaine.Ciblage;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.domaine.PeriodeCampagne;
import tn.tukhnanutha.campagnes.domaine.SecteurAnnonceur;
import tn.tukhnanutha.campagnes.domaine.TypePorteur;
import tn.tukhnanutha.campagnes.kafka.Messages;
import tn.tukhnanutha.campagnes.parc.RegistreParcMemoire;
import tn.tukhnanutha.campagnes.service.CampagneService;
import tn.tukhnanutha.campagnes.service.ConfigTestCampagnes;
import tn.tukhnanutha.campagnes.service.HorlogeReglable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Résultats JSON et rapport PDF de l'annonceur, relu avec PdfTextExtractor ; droits de lecture. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ConfigTestCampagnes.class)
class RapportAnnonceurTest {

    static final Instant T0 = Instant.parse("2026-11-12T08:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired PreuveDiffusion preuve;
    @Autowired CampagneService service;
    @Autowired EtatEcrans etats;
    @Autowired HorlogeDiffusion horlogeDiffusion;
    @Autowired RegistreParcMemoire registre;
    @Autowired HorlogeReglable horloge;
    @Autowired CampagneRepository campagnes;
    @Autowired AnnonceurRepository annonceurs;
    @Autowired VisuelRepository visuels;
    @Autowired CommandeDiffusionRepository traces;
    @Autowired DiffusionCumulRepository cumuls;
    @Autowired InterruptionRepository interruptions;

    long campagneId;

    static JwtRequestPostProcessor role(String role, String filiale) {
        return jwt().jwt(j -> {
            j.claim("preferred_username", role.toLowerCase());
            if (filiale != null) {
                j.claim("filiale", filiale);
            }
        }).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @BeforeEach
    void preparer() throws Exception {
        interruptions.deleteAll();
        cumuls.deleteAll();
        traces.deleteAll();
        campagnes.deleteAll();
        visuels.deleteAll();
        annonceurs.deleteAll();
        etats.vider();
        horlogeDiffusion.reinitialiser();
        preuve.reinitialiser();
        horloge.regler(T0);
        registre.vider();
        registre.enregistrer(new EcranParc("TN-TUN-001", "Tunis", TypePorteur.A, "EN_SERVICE"));
        registre.enregistrer(new EcranParc("TN-SFX-001", "Sfax", TypePorteur.C, "EN_SERVICE"));
        var annonceur = service.creerAnnonceur("Délice SA", "Sami", "s@d.tn", null, SecteurAnnonceur.COMMERCE);
        var vue = service.creer(new CampagneService.DonneesCampagne(annonceur.id(), "Soldes d'hiver",
                new PeriodeCampagne(LocalDate.of(2026, 11, 12), LocalDate.of(2026, 11, 20)),
                List.of(new Creneau(LocalTime.of(0, 0), LocalTime.of(23, 59))),
                new Ciblage(Set.of("Tunis", "Sfax"), null, null)));
        campagneId = vue.campagne().id();
        BufferedImage img = new BufferedImage(800, 450, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, "png", o);
        service.televerserVisuel(campagneId, "a.png", o.toByteArray());
        service.valider(campagneId);
        // 6 pas de 5 s : Tunis diffuse partout, Sfax a l'écran éteint à partir du pas 3
        String contenu = "camp-" + campagneId;
        mesure(0, true, true, contenu);
        preuve.evaluer();
        for (int i = 1; i <= 6; i++) {
            horloge.avancer(Duration.ofSeconds(5));
            mesure(i, true, i < 3, contenu);
            preuve.evaluer();
        }
    }

    void mesure(int pas, boolean tunis, boolean sfaxAllume, String contenu) {
        int minutes = 8 * 60 + pas * 24;
        String heure = String.format("%02d:%02d", minutes / 60, minutes % 60);
        etats.appliquerMesure(new Messages.MesureRecue("TN-TUN-001", horloge.instant(), heure, 12, tunis, contenu, null, null, null));
        etats.appliquerMesure(new Messages.MesureRecue("TN-SFX-001", horloge.instant(), heure, 8, sfaxAllume, contenu, null, null, null));
    }

    @Test
    void lesResultatsJsonDonnentHeuresTauxAudienceEtInterruptions() throws Exception {
        mvc.perform(get("/api/campagnes/" + campagneId + "/resultats").with(role("DIRECTION", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annonceurNom").value("Délice SA"))
                .andExpect(jsonPath("$.titre").value("Soldes d'hiver"))
                .andExpect(jsonPath("$.ecrans.length()").value(2))
                .andExpect(jsonPath("$.villes.length()").value(2))
                .andExpect(jsonPath("$.villes[0].ville").value("Sfax"))
                .andExpect(jsonPath("$.heuresPrevues").value(4.8))   // 2 écrans × 6 pas × 1440 s = 2,4 h chacun
                .andExpect(jsonPath("$.interruptions.length()").value(1))
                .andExpect(jsonPath("$.interruptions[0].cause").value("ECRAN_ETEINT"))
                .andExpect(jsonPath("$.interruptions[0].porteurCode").value("TN-SFX-001"))
                .andExpect(jsonPath("$.noteHeures").exists());
    }

    @Test
    void lePdfContientLesSectionsDemandeesEtLesChiffres() throws Exception {
        byte[] pdf = mvc.perform(get("/api/campagnes/" + campagneId + "/rapport").param("format", "pdf")
                        .with(role("RESPONSABLE_FILIALE", "TPUB")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"rapport-annonceur-" + campagneId + ".pdf\""))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        PdfReader lecteur = new PdfReader(pdf);
        StringBuilder texte = new StringBuilder();
        for (int p = 1; p <= lecteur.getNumberOfPages(); p++) {
            texte.append(new PdfTextExtractor(lecteur).getTextFromPage(p)).append('\n');
        }
        assertThat(texte.toString())
                .contains("Rapport de diffusion")
                .contains("Annonceur : Délice SA")
                .contains("Campagne : Soldes d'hiver (En cours)")
                .contains("Période : du 12/11/2026 au 20/11/2026")
                .contains("Heures diffusées par ville")
                .contains("Heures diffusées par écran")
                .contains("Taux de diffusion par rapport au prévu")
                .contains("Audience estimée")
                .contains("Sfax").contains("Tunis")
                .contains("TN-SFX-001").contains("TN-TUN-001")
                .contains("Interruptions")
                .contains("Écran éteint")
                .contains("heure simulée");
    }

    @Test
    void droitsDeLecture() throws Exception {
        String chemin = "/api/campagnes/" + campagneId + "/rapport";
        for (var r : List.of(role("ADMIN", null), role("OPERATEUR", null), role("DIRECTION", null),
                role("RESPONSABLE_FILIALE", "TPUB"))) {
            mvc.perform(get(chemin).with(r)).andExpect(status().isOk());
        }
        for (var r : List.of(role("RESPONSABLE_FILIALE", "AEROLINK"), role("TECHNICIEN", null))) {
            mvc.perform(get(chemin).with(r)).andExpect(status().isForbidden());
            mvc.perform(get(chemin.replace("rapport", "resultats")).with(r)).andExpect(status().isForbidden());
        }
        mvc.perform(get(chemin)).andExpect(status().isUnauthorized());
        mvc.perform(get(chemin).param("format", "xlsx").with(role("ADMIN", null))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/campagnes/999999/rapport").with(role("ADMIN", null))).andExpect(status().isNotFound());
    }
}
