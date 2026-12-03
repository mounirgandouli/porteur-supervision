package tn.tukhnanutha.campagnes.diffusion;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tn.tukhnanutha.campagnes.depot.AnnonceurRepository;
import tn.tukhnanutha.campagnes.depot.CampagneRepository;
import tn.tukhnanutha.campagnes.depot.CommandeDiffusionRepository;
import tn.tukhnanutha.campagnes.depot.DiffusionCumulRepository;
import tn.tukhnanutha.campagnes.depot.InterruptionRepository;
import tn.tukhnanutha.campagnes.depot.VisuelRepository;
import tn.tukhnanutha.campagnes.domaine.CauseInterruption;
import tn.tukhnanutha.campagnes.domaine.Ciblage;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.domaine.PeriodeCampagne;
import tn.tukhnanutha.campagnes.domaine.SecteurAnnonceur;
import tn.tukhnanutha.campagnes.domaine.TypePorteur;
import tn.tukhnanutha.campagnes.kafka.Messages;
import tn.tukhnanutha.campagnes.kafka.PublicateurCampagnes.EvenementInterruption;
import tn.tukhnanutha.campagnes.parc.RegistreParcMemoire;
import tn.tukhnanutha.campagnes.service.CampagneService;
import tn.tukhnanutha.campagnes.service.ConfigTestCampagnes;
import tn.tukhnanutha.campagnes.service.HorlogeReglable;
import tn.tukhnanutha.campagnes.service.ResultatsService;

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
import static org.assertj.core.api.Assertions.within;

/** Preuve de diffusion : temps prévu / diffusé, interruptions, audience et signalement des extinctions (BF11). */
@SpringBootTest
@Import(ConfigTestCampagnes.class)
class PreuveDiffusionTest {

    static final Instant T0 = Instant.parse("2026-11-12T08:00:00Z");

    @Autowired PreuveDiffusion preuve;
    @Autowired ResultatsService resultats;
    @Autowired CampagneService service;
    @Autowired EtatEcrans etats;
    @Autowired HorlogeDiffusion horlogeDiffusion;
    @Autowired RegistreParcMemoire registre;
    @Autowired HorlogeReglable horloge;
    @Autowired ConfigTestCampagnes.PublicateurFaux publicateur;
    @Autowired CampagneRepository campagnes;
    @Autowired AnnonceurRepository annonceurs;
    @Autowired VisuelRepository visuels;
    @Autowired CommandeDiffusionRepository traces;
    @Autowired DiffusionCumulRepository cumuls;
    @Autowired InterruptionRepository interruptions;

    long campagneId;

    @BeforeEach
    void preparer() throws Exception {
        interruptions.deleteAll();
        cumuls.deleteAll();
        traces.deleteAll();
        campagnes.deleteAll();
        visuels.deleteAll();
        annonceurs.deleteAll();
        publicateur.evenements.clear();
        etats.vider();
        horlogeDiffusion.reinitialiser();
        preuve.reinitialiser();
        horloge.regler(T0);
        registre.vider();
        registre.enregistrer(new EcranParc("TN-TUN-001", "Tunis", TypePorteur.A, "EN_SERVICE"));
        registre.enregistrer(new EcranParc("TN-TUN-002", "Tunis", TypePorteur.B, "EN_SERVICE"));
        registre.enregistrer(new EcranParc("TN-SFX-001", "Sfax", TypePorteur.C, "EN_SERVICE"));
        var annonceur = service.creerAnnonceur("Délice SA", "Sami", "s@d.tn", null, SecteurAnnonceur.COMMERCE);
        // créneau presque toute la journée simulée : le test fait passer plusieurs dizaines de secondes réelles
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
    }

    /** Heure simulée « HH:mm » à ×288 : 5 s réelles = 24 min. */
    String heure(int pas) {
        int minutes = 8 * 60 + pas * 24;
        return String.format("%02d:%02d", (minutes / 60) % 24, minutes % 60);
    }

    void mesure(String code, int pas, boolean ecran, String contenu, int wifi) {
        etats.appliquerMesure(new Messages.MesureRecue(code, horloge.instant(), heure(pas), wifi, ecran, contenu, null, null, null));
    }

    /** Un pas de 5 s : mesures fraîches des trois écrans (002 selon {@code ecran002}), puis évaluation. */
    void pas(int numero, boolean ecran002, String contenu002) {
        horloge.avancer(Duration.ofSeconds(5));
        mesure("TN-TUN-001", numero, true, "camp-" + campagneId, 10);
        mesure("TN-TUN-002", numero, ecran002, contenu002, 20);
        mesure("TN-SFX-001", numero, true, "camp-" + campagneId, 30);
        preuve.evaluer();
    }

    @Test
    void tempsPrevuDiffuseTauxAudienceEtVillesQuandToutVaBien() {
        mesure("TN-TUN-001", 0, true, "camp-" + campagneId, 10);
        mesure("TN-TUN-002", 0, true, "camp-" + campagneId, 20);
        mesure("TN-SFX-001", 0, true, "camp-" + campagneId, 30);
        assertThat(preuve.evaluer()).as("premier pas : rien n'est compté").isZero();
        for (int i = 1; i <= 4; i++) {
            pas(i, true, "camp-" + campagneId);
        }
        var r = resultats.calculer(campagneId);
        // 4 pas × 5 s réelles × 288 = 5760 s simulées par écran
        assertThat(r.ecrans()).hasSize(3);
        assertThat(r.ecrans()).allSatisfy(e -> {
            assertThat(e.prevuS()).isCloseTo(5760, within(0.5));
            assertThat(e.diffuseS()).isCloseTo(5760, within(0.5));
            assertThat(e.taux()).isEqualTo(1.0);
        });
        assertThat(r.taux()).isEqualTo(1.0);
        assertThat(r.audience()).as("10 + 20 + 30 utilisateurs en moyenne").isCloseTo(60, within(0.01));
        assertThat(r.utilisateurHeures()).isCloseTo((10 + 20 + 30) * 5760 / 3600.0, within(0.01));
        assertThat(r.villes()).extracting(ResultatsService.ParVille::ville).containsExactly("Sfax", "Tunis");
        assertThat(r.villes().get(1).ecrans()).isEqualTo(2);
        assertThat(r.villes().get(1).diffuseS()).isCloseTo(2 * 5760.0, within(1.0));
        assertThat(r.interruptions()).isEmpty();
        assertThat(publicateur.evenements).isEmpty();
    }

    @Test
    void ecranEteintEstUneInterruptionPuisUnIncidentApresConfirmation() {
        mesure("TN-TUN-001", 0, true, "camp-" + campagneId, 10);
        mesure("TN-TUN-002", 0, true, "camp-" + campagneId, 20);
        preuve.evaluer();
        pas(1, true, "camp-" + campagneId);
        // l'écran 002 s'éteint à partir du pas 2, 7 pas (35 s réelles) de suite
        for (int i = 2; i <= 8; i++) {
            pas(i, false, "camp-" + campagneId);
            if (i < 8) {
                assertThat(publicateur.evenements).as("pas %d : délai de confirmation non écoulé", i).isEmpty();
            }
        }
        assertThat(publicateur.evenements).hasSize(1);
        EvenementInterruption debut = publicateur.evenements.get(0);
        assertThat(debut.type()).isEqualTo(EvenementInterruption.DEBUT);
        assertThat(debut.porteurCode()).isEqualTo("TN-TUN-002");
        assertThat(debut.cause()).isEqualTo(CauseInterruption.ECRAN_ETEINT);
        assertThat(debut.campagneTitre()).isEqualTo("Soldes d'hiver");
        assertThat(debut.annonceur()).isEqualTo("Délice SA");
        pas(9, false, "camp-" + campagneId);
        assertThat(publicateur.evenements).as("une seule notification par interruption").hasSize(1);

        // l'écran se rallume : l'interruption est close, la fin est signalée
        pas(10, true, "camp-" + campagneId);
        assertThat(publicateur.evenements).hasSize(2);
        assertThat(publicateur.evenements.get(1).type()).isEqualTo(EvenementInterruption.FIN);
        assertThat(publicateur.evenements.get(1).interruptionId()).isEqualTo(debut.interruptionId());

        var r = resultats.calculer(campagneId);
        var e002 = r.ecrans().stream().filter(e -> e.code().equals("TN-TUN-002")).findFirst().orElseThrow();
        assertThat(e002.taux()).isLessThan(1.0);
        assertThat(e002.perduParCause().get(CauseInterruption.ECRAN_ETEINT)).isCloseTo(8 * 1440.0, within(1.0)); // pas 2 à 9
        assertThat(e002.diffuseS() + e002.perduParCause().get(CauseInterruption.ECRAN_ETEINT))
                .isCloseTo(e002.prevuS(), within(1.0));
        assertThat(e002.interruptions()).isEqualTo(1);
        assertThat(r.interruptions()).singleElement().satisfies(i -> {
            assertThat(i.cause()).isEqualTo(CauseInterruption.ECRAN_ETEINT);
            assertThat(i.fin()).isNotNull();
            assertThat(i.dureeSimS()).isCloseTo(8 * 1440.0, within(1.0));
            assertThat(i.dureeReelleS()).isEqualTo(40);
            assertThat(i.ville()).isEqualTo("Tunis");
        });
        // les autres écrans n'ont rien perdu
        assertThat(r.ecrans().stream().filter(e -> !e.code().equals("TN-TUN-002"))).allSatisfy(e -> assertThat(e.taux()).isEqualTo(1.0));
    }

    @Test
    void uneAlerteEcranActiveFaitDeLExtinctionUnePanne() {
        etats.appliquerAlerte(new Messages.AlerteRecue(77L, "TN-TUN-001", "ECRAN_ACTIF", "OUVERTE"));
        mesure("TN-TUN-001", 0, false, "camp-" + campagneId, 10);
        preuve.evaluer();
        for (int i = 1; i <= 7; i++) {
            horloge.avancer(Duration.ofSeconds(5));
            mesure("TN-TUN-001", i, false, "camp-" + campagneId, 10);
            preuve.evaluer();
        }
        assertThat(publicateur.evenements).extracting(EvenementInterruption::cause).containsExactly(CauseInterruption.PANNE);
    }

    @Test
    void horsLigneEtMauvaisContenuNeSontPasDiffuses() {
        mesure("TN-TUN-001", 0, true, "camp-" + campagneId, 10);
        mesure("TN-SFX-001", 0, true, "campagne-standard", 30);
        preuve.evaluer();
        horloge.avancer(Duration.ofSeconds(5));
        mesure("TN-TUN-001", 1, true, "camp-" + campagneId, 10);
        mesure("TN-SFX-001", 1, true, "campagne-standard", 30); // commande pas encore appliquée
        // TN-TUN-002 : aucune mesure du tout
        preuve.evaluer();
        var r = resultats.calculer(campagneId);
        var sfax = r.ecrans().stream().filter(e -> e.code().equals("TN-SFX-001")).findFirst().orElseThrow();
        assertThat(sfax.diffuseS()).isZero();
        assertThat(sfax.perduParCause()).containsKey(CauseInterruption.CONTENU_NON_AFFICHE);
        var tun2 = r.ecrans().stream().filter(e -> e.code().equals("TN-TUN-002")).findFirst().orElseThrow();
        assertThat(tun2.diffuseS()).isZero();
        assertThat(tun2.perduParCause()).containsKey(CauseInterruption.HORS_LIGNE);
        assertThat(r.taux()).isCloseTo(1.0 / 3, within(0.01));
        // ni l'un ni l'autre ne déclenche d'incident
        for (int i = 2; i <= 9; i++) {
            horloge.avancer(Duration.ofSeconds(5));
            mesure("TN-TUN-001", i, true, "camp-" + campagneId, 10);
            mesure("TN-SFX-001", i, true, "campagne-standard", 30);
            preuve.evaluer();
        }
        assertThat(publicateur.evenements).isEmpty();
    }

    @Test
    void unEcranMaintenanceEstUnTempsPrevuNonDiffuse() {
        registre.enregistrer(new EcranParc("TN-SFX-001", "Sfax", TypePorteur.C, "EN_MAINTENANCE"));
        mesure("TN-SFX-001", 0, true, "camp-" + campagneId, 30);
        preuve.evaluer();
        pas(1, true, "camp-" + campagneId);
        var sfax = resultats.calculer(campagneId).ecrans().stream().filter(e -> e.code().equals("TN-SFX-001"))
                .findFirst().orElseThrow();
        assertThat(sfax.prevuS()).isGreaterThan(0);
        assertThat(sfax.diffuseS()).isZero();
        assertThat(sfax.perduParCause()).containsKey(CauseInterruption.MAINTENANCE);
    }

    @Test
    void lesCumulsSontReprisAuRedemarrage() {
        mesure("TN-TUN-001", 0, true, "camp-" + campagneId, 10);
        preuve.evaluer();
        pas(1, true, "camp-" + campagneId);
        double avant = resultats.calculer(campagneId).diffuseS();
        assertThat(avant).isGreaterThan(0);
        preuve.reinitialiser(); // simule un redémarrage : l'état en mémoire est perdu, les cumuls viennent de la base
        horlogeDiffusion.reinitialiser();
        mesure("TN-TUN-001", 2, true, "camp-" + campagneId, 10);
        preuve.evaluer();
        pas(3, true, "camp-" + campagneId);
        assertThat(resultats.calculer(campagneId).diffuseS()).isGreaterThan(avant);
    }
}
