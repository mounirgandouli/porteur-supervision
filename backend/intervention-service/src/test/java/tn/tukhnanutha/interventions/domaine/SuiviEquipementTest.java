package tn.tukhnanutha.interventions.domaine;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement.Controle;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement.Donnees;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement.Historique;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement.Pose;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement.RemplacementOuvert;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement.Seuils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static tn.tukhnanutha.interventions.domaine.ResultatControle.*;

/** Calcul du suivi des équipements : aucune base, aucun Spring. */
class SuiviEquipementTest {

    private static final Instant T0 = Instant.parse("2026-10-01T08:00:00Z");
    private static final String P = "TN-SOU-001";
    private static final DomaineControle D = DomaineControle.ECRAN;

    private static Instant jour(int n) { return T0.plusSeconds(86_400L * n); }

    private static Controle controle(long id, int jour, ResultatControle resultat) {
        return new Controle(P, D, id, jour(jour), resultat, "Contrôle n° " + id, null);
    }

    private static Controle controleAvecPiece(long id, int jour, ResultatControle resultat, String ref, String serie) {
        return new Controle(P, D, id, jour(jour), resultat, "Remplacement " + id, new PieceRemplacee(ref, serie));
    }

    private static Pose installation(int jour, String ref) {
        return new Pose(P, D, ActionEquipement.INSTALLATION_INITIALE, ref, "SN-" + ref, null, null, jour(jour), null, "operateur");
    }

    private static Pose remplacement(long intervention, int jour, String ref, String precedente) {
        return new Pose(P, D, ActionEquipement.REMPLACEMENT, ref, "SN-" + ref, precedente, "SN-" + precedente,
                jour(jour), intervention, "technicien");
    }

    private static Historique un(List<Pose> poses, List<Controle> controles, List<RemplacementOuvert> ouverts, Seuils seuils) {
        var resultat = SuiviEquipement.calculer(new Donnees(poses, controles, ouverts), seuils);
        assertEquals(1, resultat.size());
        return resultat.getFirst();
    }

    private static Historique un(List<Pose> poses, List<Controle> controles) {
        return un(poses, controles, List.of(), Seuils.PAR_DEFAUT);
    }

    @Test
    void sansDefautLEquipementEstEnSuiviNormalAvecSaPieceInstallee() {
        var h = un(List.of(installation(0, "ECR-INIT")), List.of(controle(1, 5, CONFORME)));
        assertEquals(EtatSuiviEquipement.SUIVI_NORMAL, h.etatSuivi());
        assertFalse(h.remplacementRecommande());
        assertEquals(0, h.signalements());
        assertEquals("ECR-INIT", h.referenceInstallee());
        assertEquals("SN-ECR-INIT", h.numeroSerieInstalle());
        assertNull(h.interventionSuiviId());
    }

    @Test
    void unControleConformeApresLInstallationInitialeNeDevientPasUneResolution() {
        // Il n'y a eu aucun remplacement : « résolue » n'aurait aucun sens.
        var h = un(List.of(installation(0, "ECR-INIT")), List.of(controle(1, 3, CONFORME)));
        assertEquals(EtatSuiviEquipement.SUIVI_NORMAL, h.etatSuivi());
    }

    @Test
    void troisSignalementsRecommandentUnRemplacement() {
        var h = un(List.of(), List.of(controle(1, 1, A_SURVEILLER), controle(2, 2, REPARATION_NECESSAIRE),
                controle(3, 3, A_SURVEILLER)));
        assertEquals(3, h.signalements());
        assertEquals(1, h.reparationsNecessaires());
        assertTrue(h.remplacementRecommande());
        assertEquals(EtatSuiviEquipement.A_TRAITER, h.etatSuivi());
        assertEquals(jour(3), h.dernierSignalement());
        assertTrue(h.recommandation().contains("3 signalements ou 2 réparations"));
    }

    @Test
    void deuxSignalementsNeSuffisentPasMaisDeuxReparationsOui() {
        assertFalse(un(List.of(), List.of(controle(1, 1, A_SURVEILLER), controle(2, 2, A_SURVEILLER))).remplacementRecommande());
        var h = un(List.of(), List.of(controle(1, 1, REPARATION_NECESSAIRE), controle(2, 2, REPARATION_NECESSAIRE)));
        assertTrue(h.remplacementRecommande());
        assertEquals(2, h.reparationsNecessaires());
    }

    @Test
    void lesControlesConformesNeSontPasDesSignalements() {
        var h = un(List.of(), List.of(controle(1, 1, CONFORME), controle(2, 2, CONFORME), controle(3, 3, CONFORME),
                controle(4, 4, A_SURVEILLER)));
        assertEquals(1, h.signalements());
        assertFalse(h.remplacementRecommande());
    }

    @Test
    void lesSeuilsSontConfigurables() {
        var controles = List.of(controle(1, 1, A_SURVEILLER), controle(2, 2, A_SURVEILLER));
        assertTrue(un(List.of(), controles, List.of(), new Seuils(2, 5)).remplacementRecommande());
        assertFalse(un(List.of(), controles, List.of(), new Seuils(5, 5)).remplacementRecommande());
        var reparations = List.of(controle(1, 1, REPARATION_NECESSAIRE));
        assertTrue(un(List.of(), reparations, List.of(), new Seuils(9, 1)).remplacementRecommande());
        assertThrows(IllegalArgumentException.class, () -> new Seuils(0, 2));
        assertThrows(IllegalArgumentException.class, () -> new Seuils(3, 0));
    }

    @Test
    void lesDefautsAnterieursALaDernierePoseSontOublies() {
        var h = un(List.of(installation(0, "ECR-INIT"), remplacement(9, 10, "ECR-NEUF", "ECR-INIT")),
                List.of(controle(1, 1, A_SURVEILLER), controle(2, 2, A_SURVEILLER), controle(3, 3, A_SURVEILLER),
                        controleAvecPiece(9, 10, REPARATION_NECESSAIRE, "ECR-NEUF", "SN-ECR-NEUF")));
        assertEquals(0, h.signalements());
        assertEquals(0, h.reparationsNecessaires());
        assertFalse(h.remplacementRecommande());
        assertEquals("ECR-NEUF", h.referenceInstallee());
        assertEquals(jour(10), h.dateInstallation());
    }

    @Test
    void leControleQuiPoseLaPieceNeComptePasMemeSaDateEstPosterieure() {
        // Horloges décalées de quelques millisecondes : le contrôle d'origine ne se compte pas lui-même.
        var pose = new Pose(P, D, ActionEquipement.REMPLACEMENT, "ECR-NEUF", "SN", "ECR-VIEUX", "SN-V", jour(10), 9L, "t");
        var c = new Controle(P, D, 9, jour(10).plusMillis(5), REPARATION_NECESSAIRE, "r", new PieceRemplacee("ECR-NEUF", "SN"));
        var h = un(List.of(pose), List.of(c));
        assertEquals(0, h.signalements());
    }

    @Test
    void apresRemplacementLeSuiviPasseParAVerifierResolueOuRouverte() {
        var pose = remplacement(9, 10, "ECR-NEUF", "ECR-VIEUX");
        var posant = controleAvecPiece(9, 10, REPARATION_NECESSAIRE, "ECR-NEUF", "SN-ECR-NEUF");

        var averifier = un(List.of(pose), List.of(posant));
        assertEquals(EtatSuiviEquipement.A_VERIFIER, averifier.etatSuivi());
        assertEquals(9L, averifier.interventionSuiviId());
        assertFalse(averifier.remplacementRecommande());

        var resolue = un(List.of(pose), List.of(posant, controle(12, 12, CONFORME)));
        assertEquals(EtatSuiviEquipement.RESOLUE, resolue.etatSuivi());
        assertEquals(12L, resolue.interventionSuiviId());
        assertFalse(resolue.remplacementRecommande());

        var rouverte = un(List.of(pose), List.of(posant, controle(12, 12, CONFORME), controle(13, 13, A_SURVEILLER)));
        assertEquals(EtatSuiviEquipement.REOUVERTE, rouverte.etatSuivi());
        assertEquals(13L, rouverte.interventionSuiviId());
        assertTrue(rouverte.remplacementRecommande(), "un défaut revenu après la pose rouvre la recommandation");
        assertEquals(1, rouverte.signalements());
    }

    @Test
    void unRemplacementOuvertDonneLEtatPlanifieeOuEnCoursAvecSonNumero() {
        var controles = List.of(controle(1, 1, A_SURVEILLER), controle(2, 2, REPARATION_NECESSAIRE), controle(3, 3, A_SURVEILLER));
        var planifie = un(List.of(), controles, List.of(new RemplacementOuvert(P, D, 42, false)), Seuils.PAR_DEFAUT);
        assertEquals(EtatSuiviEquipement.PLANIFIEE, planifie.etatSuivi());
        assertEquals(42L, planifie.interventionSuiviId());
        assertTrue(planifie.remplacementRecommande());
        assertEquals("Remplacement planifié (intervention n° 42).", planifie.recommandation());

        var enCours = un(List.of(), controles, List.of(new RemplacementOuvert(P, D, 42, true)), Seuils.PAR_DEFAUT);
        assertEquals(EtatSuiviEquipement.EN_COURS, enCours.etatSuivi());
        assertEquals("Remplacement en cours (intervention n° 42).", enCours.recommandation());
    }

    @Test
    void toutesLesPhrasesDeRecommandationSontCompletesAvecLeNumeroEtSansDieseOrphelin() {
        for (EtatSuiviEquipement etat : EtatSuiviEquipement.values()) {
            for (boolean active : new boolean[]{true, false}) {
                String texte = SuiviEquipement.recommandation(etat, active, 77L, Seuils.PAR_DEFAUT);
                assertTrue(texte.endsWith("."), texte);
                assertFalse(texte.contains("#"), texte);
                assertFalse(texte.contains("n° ;") || texte.endsWith("n° ."), texte);
            }
        }
        assertTrue(SuiviEquipement.recommandation(EtatSuiviEquipement.PLANIFIEE, true, 77L, Seuils.PAR_DEFAUT).contains("n° 77"));
        assertTrue(SuiviEquipement.recommandation(EtatSuiviEquipement.A_VERIFIER, false, 77L, Seuils.PAR_DEFAUT).contains("n° 77"));
        assertTrue(SuiviEquipement.recommandation(EtatSuiviEquipement.RESOLUE, false, 77L, Seuils.PAR_DEFAUT).contains("n° 77"));
        assertTrue(SuiviEquipement.recommandation(EtatSuiviEquipement.REOUVERTE, true, 77L, Seuils.PAR_DEFAUT).contains("n° 77"));
        // sans numéro connu, pas de « n° » vide
        assertFalse(SuiviEquipement.recommandation(EtatSuiviEquipement.PLANIFIEE, true, null, Seuils.PAR_DEFAUT).contains("n°"));
    }

    @Test
    void uneAnciennePieceSansEvenementDeJournalCompteCommeUnRemplacement() {
        var h = un(List.of(), List.of(controle(1, 1, A_SURVEILLER), controle(2, 2, A_SURVEILLER),
                controleAvecPiece(3, 3, REPARATION_NECESSAIRE, "ECR-OLD", "SN-OLD"), controle(4, 4, A_SURVEILLER)));
        assertEquals("ECR-OLD", h.referenceInstallee());
        assertEquals(1, h.signalements());
        assertEquals(jour(3), h.dateInstallation());
        assertEquals(EtatSuiviEquipement.REOUVERTE, h.etatSuivi());
    }

    @Test
    void leJournalEstDuPlusRecentAuPlusAncienAvecInstallationEtAnciennePiece() {
        var h = un(List.of(installation(0, "ECR-INIT"), remplacement(9, 10, "ECR-NEUF", "ECR-INIT")),
                List.of(controle(1, 4, A_SURVEILLER), controleAvecPiece(9, 10, REPARATION_NECESSAIRE, "ECR-NEUF", "SN-ECR-NEUF")));
        var journal = h.journal();
        assertEquals(3, journal.size());
        assertEquals("REMPLACEMENT", journal.get(0).action());
        assertEquals("ECR-NEUF", journal.get(0).referencePiece());
        assertEquals("ECR-INIT", journal.get(0).referencePrecedente());
        assertEquals("SN-ECR-INIT", journal.get(0).numeroSeriePrecedent());
        assertEquals("CONTROLE", journal.get(1).action());
        assertEquals("A_SURVEILLER", journal.get(1).resultat());
        assertEquals("INSTALLATION_INITIALE", journal.get(2).action());
        assertNull(journal.get(2).interventionId());
        assertTrue(journal.get(2).rapport().contains("operateur"));
    }

    @Test
    void leCalculRegroupeParPorteurEtDomaineEtClasseLesPlusSignalesEnPremier() {
        var controles = new ArrayList<Controle>();
        controles.add(controle(1, 1, A_SURVEILLER));
        controles.add(new Controle("TN-SFX-002", DomaineControle.RESEAU, 2, jour(2), A_SURVEILLER, "r", null));
        controles.add(new Controle("TN-SFX-002", DomaineControle.RESEAU, 3, jour(3), A_SURVEILLER, "r", null));
        var poses = List.of(new Pose("TN-TUN-003", DomaineControle.METEO, ActionEquipement.INSTALLATION_INITIALE, "M", "S",
                null, null, jour(0), null, "op"));
        var resultat = SuiviEquipement.calculer(new Donnees(poses, controles, List.of()), Seuils.PAR_DEFAUT);
        assertEquals(3, resultat.size());
        assertEquals("TN-SFX-002", resultat.get(0).porteurCode());
        assertEquals(2, resultat.get(0).signalements());
        assertEquals(P, resultat.get(1).porteurCode());
        assertEquals("TN-TUN-003", resultat.get(2).porteurCode());
    }

    // ------------------------------------------------------------------ cas de recette TN-SOU-001 / ÉCRAN

    /**
     * Recette manuelle : équipement Écran inventorié puis remplacé (intervention 15), deux contrôles ÉCRAN « réparation
     * nécessaire » terminés après la pose (26 et 28, sans pièce posée), et une intervention ÉCRAN encore en cours (27) qui
     * n'est pas un remplacement planifié. La ligne doit exister, compter 2 réparations et recommander le remplacement.
     */
    @Test
    void deuxReparationsApresLaPoseAvecUneInterventionEnCoursSurLeMemeDomaine() {
        var poses = List.of(installation(0, "ECR-TPOT-24"), remplacement(15, 1, "ECR-TPOT-25", "ECR-TPOT-24"));
        var controles = List.of(
                controle(5, 0, A_SURVEILLER),                                  // avant la pose : oublié
                controle(13, 0, REPARATION_NECESSAIRE),                        // avant la pose : oublié
                controleAvecPiece(15, 1, REPARATION_NECESSAIRE, "ECR-TPOT-25", "SN-ECR-2026-0042"), // pose : ne compte pas
                controle(28, 3, REPARATION_NECESSAIRE),                        // terminé en premier
                controle(26, 4, REPARATION_NECESSAIRE));                       // puis celui-ci : le dernier contrôle
        // #27 (ÉCRAN, en cours) n'est pas un remplacement planifié : le service ne la transmet pas comme « ouverte ».
        var h = un(poses, controles);
        assertTrue(h.inventorie());
        assertEquals(2, h.signalements());
        assertEquals(2, h.reparationsNecessaires());
        assertTrue(h.remplacementRecommande());
        assertEquals(EtatSuiviEquipement.REOUVERTE, h.etatSuivi(), "défaut revenu après le remplacement");
        assertEquals(26L, h.interventionSuiviId());
        assertEquals("ECR-TPOT-25", h.referenceInstallee());
        assertTrue(h.recommandation().contains("intervention n° 26"), h.recommandation());
    }

    @Test
    void lesMemesReparationsSurUnEquipementSeulementInventorieDeclenchentLaRecommandation() {
        var h = un(List.of(installation(0, "ECR-INIT")), List.of(controle(26, 3, REPARATION_NECESSAIRE), controle(28, 4, REPARATION_NECESSAIRE)));
        assertTrue(h.remplacementRecommande());
        assertEquals(EtatSuiviEquipement.A_TRAITER, h.etatSuivi());
        assertEquals(2, h.reparationsNecessaires());
    }

    @Test
    void unRemplacementEnCoursNeFaitJamaisDisparaitreLaLigneNiNeBloqueLeComptage() {
        var poses = List.of(installation(0, "ECR-INIT"));
        var controles = List.of(controle(26, 3, REPARATION_NECESSAIRE), controle(28, 4, REPARATION_NECESSAIRE));
        var h = un(poses, controles, List.of(new RemplacementOuvert(P, D, 27, true)), Seuils.PAR_DEFAUT);
        assertEquals(2, h.reparationsNecessaires(), "les réparations restent comptées pendant le remplacement");
        assertTrue(h.remplacementRecommande());
        assertEquals(EtatSuiviEquipement.EN_COURS, h.etatSuivi());
        assertEquals(27L, h.interventionSuiviId());
    }

    // ------------------------------------------------------------------ équipement jamais inventorié

    @Test
    void desReparationsSansEquipementInventorieSontSignaleesEtNonPresentesCommeUnePieceSuivie() {
        var h = un(List.of(), List.of(controle(21, 2, REPARATION_NECESSAIRE)));
        assertFalse(h.inventorie());
        assertNull(h.referenceInstallee());
        assertEquals(1, h.reparationsNecessaires(), "les défauts ne sont pas ignorés");
        assertFalse(h.remplacementRecommande());
        assertTrue(h.recommandation().startsWith("Équipement non inventorié"), h.recommandation());
        assertTrue(h.recommandation().contains("1 réparation(s) nécessaire(s)"), h.recommandation());
        assertFalse(h.recommandation().contains("Pièce actuellement installée"), "ne se fait pas passer pour un équipement suivi");
    }

    @Test
    void sansInventaireLeSeuilAtteintRecommandeEtLeDitDeuxFois() {
        var h = un(List.of(), List.of(controle(1, 1, REPARATION_NECESSAIRE), controle(2, 2, REPARATION_NECESSAIRE)));
        assertFalse(h.inventorie());
        assertTrue(h.remplacementRecommande());
        assertTrue(h.recommandation().startsWith("Défauts répétés (3 signalements ou 2 réparations"), h.recommandation());
        assertTrue(h.recommandation().contains("Équipement non inventorié"), "l'absence d'inventaire est dite aussi");
    }

    @Test
    void sansDefautNiInventaireLaLigneDitSimplementQuAucunePieceNEstSuivie() {
        var h = un(List.of(), List.of(controle(1, 1, CONFORME)));
        assertFalse(h.inventorie());
        assertTrue(h.recommandation().startsWith("Équipement non inventorié"), h.recommandation());
        assertEquals(0, h.signalements());
    }

    @Test
    void unRemplacementPlanifieSurUnEquipementNonInventorieGardeSonEtatEtSonNumero() {
        var h = un(List.of(), List.of(controle(1, 1, REPARATION_NECESSAIRE)),
                List.of(new RemplacementOuvert(P, D, 30, false)), Seuils.PAR_DEFAUT);
        assertEquals(EtatSuiviEquipement.PLANIFIEE, h.etatSuivi());
        assertTrue(h.recommandation().contains("intervention n° 30"));
        assertFalse(h.inventorie());
    }

    @Test
    void aucuneDonneeDonneUneListeVide() {
        assertTrue(SuiviEquipement.calculer(new Donnees(List.of(), List.of(), List.of()), Seuils.PAR_DEFAUT).isEmpty());
    }
}
