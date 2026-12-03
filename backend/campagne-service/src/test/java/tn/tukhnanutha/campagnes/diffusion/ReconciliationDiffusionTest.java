package tn.tukhnanutha.campagnes.diffusion;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tn.tukhnanutha.campagnes.depot.AnnonceurRepository;
import tn.tukhnanutha.campagnes.depot.CampagneRepository;
import tn.tukhnanutha.campagnes.depot.CommandeDiffusionRepository;
import tn.tukhnanutha.campagnes.depot.VisuelRepository;
import tn.tukhnanutha.campagnes.domaine.Ciblage;
import tn.tukhnanutha.campagnes.domaine.Creneau;
import tn.tukhnanutha.campagnes.domaine.DecisionEnvoi;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.domaine.EtatEcran;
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

/** Diffusion automatique : début et fin de créneau, suspension, refus puis nouvel essai, écran hors ligne. */
@SpringBootTest
@Import(ConfigTestCampagnes.class)
class ReconciliationDiffusionTest {

    static final Instant T0 = Instant.parse("2026-11-12T08:00:00Z"); // 09:00 à Tunis, le 12
    static final String DEFAUT = "campagne-standard";

    @Autowired ReconciliationDiffusion reconciliation;
    @Autowired CampagneService service;
    @Autowired EtatEcrans etats;
    @Autowired RegistreParcMemoire registre;
    @Autowired HorlogeDiffusion horlogeDiffusion;
    @Autowired HorlogeReglable horloge;
    @Autowired ConfigTestCampagnes.EnvoiFaux envoi;
    @Autowired CommandeDiffusionRepository traces;
    @Autowired CampagneRepository campagnes;
    @Autowired AnnonceurRepository annonceurs;
    @Autowired VisuelRepository visuels;

    long campagneId;

    @BeforeEach
    void preparer() throws Exception {
        traces.deleteAll();
        campagnes.deleteAll();
        visuels.deleteAll();
        annonceurs.deleteAll();
        envoi.vider();
        etats.vider();
        horlogeDiffusion.reinitialiser();
        horloge.regler(T0);
        registre.vider();
        for (String code : List.of("TN-TUN-001", "TN-TUN-002")) {
            registre.enregistrer(new EcranParc(code, "Tunis", TypePorteur.A, "EN_SERVICE"));
        }
        var annonceur = service.creerAnnonceur("Délice SA", "Sami", "s@d.tn", null, SecteurAnnonceur.COMMERCE);
        var vue = service.creer(new CampagneService.DonneesCampagne(annonceur.id(), "Soldes",
                new PeriodeCampagne(LocalDate.of(2026, 11, 12), LocalDate.of(2026, 11, 20)),
                List.of(new Creneau(LocalTime.of(18, 0), LocalTime.of(20, 0))), new Ciblage(Set.of("Tunis"), null, null)));
        campagneId = vue.campagne().id();
        BufferedImage img = new BufferedImage(800, 450, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, "png", o);
        service.televerserVisuel(campagneId, "a.png", o.toByteArray());
        assertThat(service.valider(campagneId).campagne().statut().name()).isEqualTo("EN_COURS");
    }

    /** Mesure fraîche de l'écran à l'instant courant de l'horloge. */
    void mesure(String code, String heure, String contenu, boolean ecran) {
        etats.appliquerMesure(new Messages.MesureRecue(code, horloge.instant(), heure, 10, ecran, contenu, null, null, null));
    }

    void mesures(String heure, String contenu) {
        mesure("TN-TUN-001", heure, contenu, true);
        mesure("TN-TUN-002", heure, contenu, true);
    }

    @Test
    void debutDeCreneauEnvoieLeContenuPuisFinDeCreneauRetabliLeDefaut() {
        mesures("16:59", DEFAUT);
        assertThat(reconciliation.reconcilier()).as("hors créneau, contenu par défaut déjà affiché").isZero();

        horloge.avancer(Duration.ofSeconds(5)); // 17:59 + 24 min simulées = 18:23
        mesures("18:23", DEFAUT);
        assertThat(reconciliation.reconcilier()).isEqualTo(2);
        assertThat(envoi.envoyees).containsExactlyInAnyOrder("TN-TUN-001:camp-" + campagneId, "TN-TUN-002:camp-" + campagneId);
        assertThat(traces.findAll()).hasSize(2).allMatch(t -> t.getCampagneId().equals(campagneId));

        // les écrans affichent la campagne : plus rien à envoyer
        mesures("18:24", "camp-" + campagneId);
        assertThat(reconciliation.reconcilier()).isZero();

        // fin du créneau (20:05) : retour au contenu par défaut
        horloge.avancer(Duration.ofSeconds(16));
        mesures("20:05", "camp-" + campagneId);
        envoi.envoyees.clear();
        assertThat(reconciliation.reconcilier()).isEqualTo(2);
        assertThat(envoi.envoyees).containsExactlyInAnyOrder("TN-TUN-001:" + DEFAUT, "TN-TUN-002:" + DEFAUT);
    }

    @Test
    void leDebutDeCreneauEstAnticipeDeLaLatenceDeLaCommandeMaisPasLaFin() {
        // 8 s réelles d'anticipation = 38,4 min simulées à 288× : à 17:00, le créneau de 18:00 n'est pas encore atteint
        mesures("17:00", DEFAUT);
        assertThat(reconciliation.reconcilier()).isZero();

        // à 17:30, la commande part pour que le contenu soit affiché à 18:00 (et non 18:00 + latence)
        horloge.avancer(Duration.ofSeconds(1)); // 17:00 + 4,8 min = 17:04
        mesures("17:30", DEFAUT);
        assertThat(reconciliation.reconcilier()).isEqualTo(2);
        assertThat(envoi.envoyees).contains("TN-TUN-001:camp-" + campagneId);

        // la fin n'est pas anticipée : à 19:59 la campagne reste affichée, le retour au défaut n'a lieu qu'après 20:00
        horloge.avancer(Duration.ofSeconds(10));
        mesures("19:59", "camp-" + campagneId);
        envoi.envoyees.clear();
        assertThat(reconciliation.reconcilier()).isZero();
    }

    @Test
    void refusPuisNouvelEssaiApresLAttente() {
        horloge.avancer(Duration.ofSeconds(5));
        envoi.refus.add("TN-TUN-002");
        mesures("18:23", DEFAUT);
        assertThat(reconciliation.reconcilier()).isEqualTo(2);
        assertThat(envoi.envoyees).containsExactly("TN-TUN-001:camp-" + campagneId);
        assertThat(traces.findAll()).extracting("statut").containsExactlyInAnyOrder("ENVOYEE", "REFUSEE");

        // 10 s plus tard : l'attente de 60 s n'est pas écoulée, TN-TUN-002 n'est pas relancé
        horloge.avancer(Duration.ofSeconds(10));
        mesure("TN-TUN-001", "18:50", "camp-" + campagneId, true);
        mesure("TN-TUN-002", "18:50", DEFAUT, true);
        assertThat(reconciliation.reconcilier()).isZero();

        // après 61 s (créneau préservé par une mesure fraîche) : deuxième tentative, qui réussit
        horloge.avancer(Duration.ofSeconds(51));
        envoi.refus.clear();
        mesure("TN-TUN-001", "19:10", "camp-" + campagneId, true);
        mesure("TN-TUN-002", "19:10", DEFAUT, true);
        assertThat(reconciliation.reconcilier()).isEqualTo(1);
        assertThat(envoi.envoyees).containsExactly("TN-TUN-001:camp-" + campagneId, "TN-TUN-002:camp-" + campagneId);
    }

    @Test
    void suspensionRamenneLesEcransAuContenuParDefaut() {
        horloge.avancer(Duration.ofSeconds(5));
        mesures("18:23", "camp-" + campagneId);
        assertThat(reconciliation.reconcilier()).isZero();
        service.suspendre(campagneId);
        assertThat(reconciliation.reconcilier()).isEqualTo(2);
        assertThat(envoi.envoyees).containsExactlyInAnyOrder("TN-TUN-001:" + DEFAUT, "TN-TUN-002:" + DEFAUT);
    }

    @Test
    void ecranHorsLigneEnMaintenanceOuSansMesureRecenteNEstPasCommande() {
        horloge.avancer(Duration.ofSeconds(5));
        mesures("18:23", DEFAUT);
        etats.appliquerStatut(new Messages.ChangementStatut("TN-TUN-001", "HORS_LIGNE"));
        registre.enregistrer(new EcranParc("TN-TUN-002", "Tunis", TypePorteur.A, "EN_MAINTENANCE"));
        assertThat(reconciliation.reconcilier()).isZero();
        assertThat(envoi.envoyees).isEmpty();

        // mesure périmée (plus de 60 s réelles)
        registre.enregistrer(new EcranParc("TN-TUN-002", "Tunis", TypePorteur.A, "EN_SERVICE"));
        horloge.avancer(Duration.ofSeconds(30));
        mesure("TN-TUN-001", "19:00", DEFAUT, true); // remet TN-TUN-001 en ligne
        horloge.avancer(Duration.ofSeconds(61));
        assertThat(reconciliation.reconcilier()).as("simulateur muet depuis 61 s, mesures périmées").isZero();
    }

    @Test
    void sansHeureSimuleeAucuneCommande() {
        // aucune mesure : l'horloge de diffusion est inconnue
        assertThat(reconciliation.reconcilier()).isZero();
        assertThat(envoi.envoyees).isEmpty();
    }

    @Test
    void serviceCommandesInjoignableEstTraceEtReessayeEnsuite() {
        horloge.avancer(Duration.ofSeconds(5));
        mesures("18:23", DEFAUT);
        envoi.indisponible = true;
        assertThat(reconciliation.reconcilier()).isEqualTo(2);
        assertThat(traces.findAll()).extracting("statut").containsOnly("INJOIGNABLE");
        assertThat(reconciliation.reconcilier()).as("attente avant nouvel essai").isZero();
    }

    @Test
    void lesCommandesOuvertesSontSuiviesJusquAuResultat() {
        horloge.avancer(Duration.ofSeconds(5));
        mesures("18:23", DEFAUT);
        reconciliation.reconcilier();
        assertThat(traces.findAll()).extracting("statut").containsOnly("ENVOYEE");
        mesures("18:24", "camp-" + campagneId);
        reconciliation.reconcilier(); // la passe suivante lit le statut final côté Commandes
        assertThat(traces.findAll()).extracting("statut").containsOnly("EXECUTEE");
    }

    // --- Décision d'envoi (pure) ---

    static final Duration PEREMPTION = Duration.ofSeconds(60);
    static final Duration BASE = Duration.ofSeconds(60);
    static final Duration PLAFOND = Duration.ofSeconds(300);

    static EtatEcran etat(String contenu) {
        return new EtatEcran("EN_SERVICE", false, T0.minusSeconds(5), true, contenu, false, 0);
    }

    @Test
    void decisionEnvoiEtAttenteProgressive() {
        assertThat(DecisionEnvoi.attente(0, BASE, PLAFOND)).isEqualTo(Duration.ZERO);
        assertThat(DecisionEnvoi.attente(1, BASE, PLAFOND)).isEqualTo(Duration.ofSeconds(60));
        assertThat(DecisionEnvoi.attente(2, BASE, PLAFOND)).isEqualTo(Duration.ofSeconds(120));
        assertThat(DecisionEnvoi.attente(3, BASE, PLAFOND)).isEqualTo(Duration.ofSeconds(240));
        assertThat(DecisionEnvoi.attente(4, BASE, PLAFOND)).isEqualTo(PLAFOND);
        assertThat(DecisionEnvoi.attente(40, BASE, PLAFOND)).isEqualTo(PLAFOND);

        assertThat(DecisionEnvoi.envoyer(etat("a"), "b", null, T0, PEREMPTION, BASE, PLAFOND)).isTrue();
        assertThat(DecisionEnvoi.envoyer(etat("b"), "b", null, T0, PEREMPTION, BASE, PLAFOND)).as("déjà affiché").isFalse();
        var essai = new DecisionEnvoi.EssaiPrecedent("b", T0.minusSeconds(30), 1);
        assertThat(DecisionEnvoi.envoyer(etat("a"), "b", essai, T0, PEREMPTION, BASE, PLAFOND)).isFalse();
        assertThat(DecisionEnvoi.envoyer(etat("a"), "b", essai, T0.plusSeconds(56), PEREMPTION, BASE, PLAFOND))
                .as("mesure devenue périmée").isFalse();
        assertThat(DecisionEnvoi.envoyer(new EtatEcran("EN_SERVICE", false, T0.plusSeconds(20), true, "a", false, 0), "b",
                essai, T0.plusSeconds(31), PEREMPTION, BASE, PLAFOND)).isTrue();
        // un autre contenu voulu repart de zéro
        assertThat(DecisionEnvoi.envoyer(etat("a"), "c", essai, T0, PEREMPTION, BASE, PLAFOND)).isTrue();
        assertThat(DecisionEnvoi.envoyer(null, "b", null, T0, PEREMPTION, BASE, PLAFOND)).isFalse();
    }
}
