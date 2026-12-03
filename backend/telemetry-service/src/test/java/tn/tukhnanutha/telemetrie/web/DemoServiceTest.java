package tn.tukhnanutha.telemetrie.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tn.tukhnanutha.telemetrie.demo.CommandePanne;
import tn.tukhnanutha.telemetrie.demo.DemandePannesGroupe;
import tn.tukhnanutha.telemetrie.demo.DemandeRefuseeException;
import tn.tukhnanutha.telemetrie.demo.DemoService;
import tn.tukhnanutha.telemetrie.demo.EnvoiPannes;
import tn.tukhnanutha.telemetrie.demo.PanneSimulee;
import tn.tukhnanutha.telemetrie.demo.PorteePannes;
import tn.tukhnanutha.telemetrie.demo.ResultatPannesGroupe;
import tn.tukhnanutha.telemetrie.demo.SeveritePanne;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.MesureRepository;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import tn.tukhnanutha.telemetrie.parc.EvenementParc;
import tn.tukhnanutha.telemetrie.parc.FichePorteur;
import tn.tukhnanutha.telemetrie.parc.TypeEvenementParc;
import tn.tukhnanutha.telemetrie.service.RegistreParcService;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pannes groupées : portée, types sans écran, AUCUNE (restauration), plafond de commandes. */
@SpringBootTest(properties = "demo.max-commandes-groupe=6")
class DemoServiceTest {

    static class EnvoiMemoire implements EnvoiPannes {
        final List<CommandePanne> envoyees = new ArrayList<>();

        @Override
        public void envoyer(CommandePanne commande) {
            envoyees.add(commande);
        }
    }

    @TestConfiguration
    static class ConfigTest {
        @Bean
        @Primary
        EnvoiMemoire envoiTest() {
            return new EnvoiMemoire();
        }
    }

    @Autowired DemoService demo;
    @Autowired EnvoiMemoire envoi;
    @Autowired TelemetrieService telemetrie;
    @Autowired RegistreParcService registre;
    @Autowired PorteurRepository porteurs;
    @Autowired MesureRepository mesures;
    @Autowired AlerteActiveRepository alertes;

    @BeforeEach
    void preparer() {
        mesures.deleteAll();
        alertes.deleteAll();
        porteurs.deleteAll();
        envoi.envoyees.clear();
        // Sousse : A, B, D (D sans écran) ; Tunis : C ; Sfax : B planifié, jamais émis ; Gabès : B retiré
        simule("TN-SOU-001", "A", "Sousse", StatutParc.EN_SERVICE, true);
        simule("TN-SOU-002", "B", "Sousse", StatutParc.EN_SERVICE, true);
        simule("TN-SOU-003", "D", "Sousse", StatutParc.EN_SERVICE, true);
        simule("TN-TUN-001", "C", "Tunis", StatutParc.EN_SERVICE, true);
        simule("TN-SFA-001", "B", "Sfax", StatutParc.PLANIFIE, false);
        simule("TN-GAB-001", "B", "Gabès", StatutParc.EN_SERVICE, true);
        registre.appliquer(new EvenementParc(TypeEvenementParc.RETRAIT, "TN-GAB-001", Instant.now(), "parc-service", null,
                new FichePorteur("TN-GAB-001", TypePorteur.B, "Gabès", 33.9, 10.1, StatutParc.RETIRE, LocalDate.now(), null)));
    }

    private void simule(String code, String type, String ville, StatutParc statut, boolean aEmis) {
        var fiche = new FichePorteur(code, TypePorteur.valueOf(type), ville, 35.8, 10.6, statut, LocalDate.now(), null);
        registre.appliquer(new EvenementParc(TypeEvenementParc.AJOUT, code, Instant.now(), "parc-service", null, fiche));
        if (aEmis) {
            telemetrie.enregistrer(new TelemetrieMessage(code, type, ville, 35.8, 10.6, Instant.now(), "12:00",
                    80, 300, 40, 150, 25, 70, true, 24, 55, 18, false, null));
        }
    }

    private static DemandePannesGroupe demande(PorteePannes portee, String ville, TypePorteur type,
                                               List<PanneSimulee> pannes, Integer duree) {
        return new DemandePannesGroupe(portee, ville, type, pannes, SeveritePanne.MOYENNE, duree);
    }

    private List<String> codes() {
        return envoi.envoyees.stream().map(CommandePanne::porteurCode).distinct().sorted().toList();
    }

    @Test
    void toutLeParcSupervise_ignoreLesPlanifiesJamaisEmisEtLesRetires() {
        ResultatPannesGroupe r = demo.forcerPannesGroupe(
                demande(PorteePannes.PARC, null, null, List.of(PanneSimulee.BATTERIE), 10));
        assertEquals(4, r.porteursCibles());
        assertEquals(4, r.commandesEnvoyees());
        assertEquals(List.of("TN-SOU-001", "TN-SOU-002", "TN-SOU-003", "TN-TUN-001"), codes());
        assertTrue(envoi.envoyees.stream().allMatch(c -> c.dureeTicks() == 10 && c.severite() == SeveritePanne.MOYENNE));
    }

    @Test
    void parVilleSansTenirCompteDeLaCasse() {
        ResultatPannesGroupe r = demo.forcerPannesGroupe(
                demande(PorteePannes.VILLE, " sousse ", null, List.of(PanneSimulee.RESEAU), null));
        assertEquals(3, r.porteursCibles());
        assertEquals("sousse", r.filtre());
        assertEquals(List.of("TN-SOU-001", "TN-SOU-002", "TN-SOU-003"), codes());
        assertTrue(envoi.envoyees.stream().allMatch(c -> c.dureeTicks() == 20), "durée par défaut : 20 envois");
    }

    @Test
    void parType() {
        ResultatPannesGroupe r = demo.forcerPannesGroupe(
                demande(PorteePannes.TYPE, null, TypePorteur.B, List.of(PanneSimulee.BATTERIE), 5));
        assertEquals(1, r.porteursCibles());
        assertEquals(List.of("TN-SOU-002"), codes());
    }

    @Test
    void lEcranEstIgnoreSurUnTypeDEtCompte() {
        ResultatPannesGroupe r = demo.forcerPannesGroupe(
                demande(PorteePannes.VILLE, "Sousse", null, List.of(PanneSimulee.ECRAN), 5));
        assertEquals(3, r.porteursCibles());
        assertEquals(2, r.commandesEnvoyees());
        assertEquals(1, r.porteursIgnoresSansEcran());
        assertEquals(List.of("TN-SOU-001", "TN-SOU-002"), codes());
    }

    @Test
    void plusieursPannesSontCombineesSansDoublon() {
        ResultatPannesGroupe r = demo.forcerPannesGroupe(demande(PorteePannes.TYPE, null, TypePorteur.A,
                List.of(PanneSimulee.BATTERIE, PanneSimulee.RESEAU, PanneSimulee.BATTERIE), 5));
        assertEquals(2, r.commandesEnvoyees());
        assertEquals(List.of(PanneSimulee.BATTERIE, PanneSimulee.RESEAU),
                envoi.envoyees.stream().map(CommandePanne::panne).toList());
    }

    @Test
    void aucuneRestaureTousLesPorteursCibles() {
        ResultatPannesGroupe r = demo.forcerPannesGroupe(
                demande(PorteePannes.VILLE, "Sousse", null, List.of(PanneSimulee.AUCUNE), null));
        assertEquals(3, r.commandesEnvoyees());
        assertEquals(0, r.porteursIgnoresSansEcran());
        assertTrue(envoi.envoyees.stream().allMatch(c -> c.panne() == PanneSimulee.AUCUNE));
    }

    @Test
    void aucuneNePeutPasEtreCombineeAUneAutrePanne() {
        assertTrue(!demande(PorteePannes.PARC, null, null,
                List.of(PanneSimulee.AUCUNE, PanneSimulee.BATTERIE), null).filtresCoherents());
        assertTrue(demande(PorteePannes.PARC, null, null, List.of(PanneSimulee.AUCUNE), null).filtresCoherents());
    }

    @Test
    void leFiltreSansCorrespondanceEnvoieZeroCommande() {
        ResultatPannesGroupe r = demo.forcerPannesGroupe(
                demande(PorteePannes.VILLE, "Atlantide", null, List.of(PanneSimulee.BATTERIE), 5));
        assertEquals(0, r.porteursCibles());
        assertEquals(0, r.commandesEnvoyees());
        assertTrue(envoi.envoyees.isEmpty());
    }

    @Test
    void leFiltreVilleEstObligatoireSelonLaPortee() {
        assertTrue(!demande(PorteePannes.VILLE, " ", null, List.of(PanneSimulee.BATTERIE), null).filtresCoherents());
        assertTrue(!demande(PorteePannes.TYPE, null, null, List.of(PanneSimulee.BATTERIE), null).filtresCoherents());
    }

    @Test
    void auDessusDuPlafondLaDemandeEstRefuseeSansRienEnvoyer() {
        // 4 Porteurs x 2 pannes = 8 commandes pour un plafond de 6
        DemandeRefuseeException e = assertThrows(DemandeRefuseeException.class, () -> demo.forcerPannesGroupe(
                demande(PorteePannes.PARC, null, null, List.of(PanneSimulee.BATTERIE, PanneSimulee.RESEAU), 5)));
        assertTrue(e.getMessage().contains("8 commandes (maximum 6)"), e.getMessage());
        assertTrue(envoi.envoyees.isEmpty(), "refus avant le premier envoi : jamais de demande partie à moitié");
    }

    @Test
    void auPlafondExactLaDemandePasse() {
        // 3 Porteurs de Sousse x 2 pannes = 6 commandes
        ResultatPannesGroupe r = demo.forcerPannesGroupe(demande(PorteePannes.VILLE, "Sousse", null,
                List.of(PanneSimulee.BATTERIE, PanneSimulee.RESEAU), 5));
        assertEquals(6, r.commandesEnvoyees());
    }

    @Test
    void lesEcransIgnoresNeComptentPasDansLePlafond() {
        // PARC + ECRAN : 3 Porteurs avec écran sur 4 -> 3 commandes, 1 ignoré
        ResultatPannesGroupe r = demo.forcerPannesGroupe(
                demande(PorteePannes.PARC, null, null, List.of(PanneSimulee.ECRAN), 5));
        assertEquals(3, r.commandesEnvoyees());
        assertEquals(1, r.porteursIgnoresSansEcran());
    }

    @Test
    void laConfigurationExposeLesReglagesReels() {
        var c = demo.configuration();
        assertEquals(6, c.maxCommandesGroupe());
        assertEquals(5, c.periodeEnvoiSecondes());
        assertEquals(20, c.dureeParDefautEnvois());
        assertEquals(720, c.dureeMaxEnvois());
    }
}
