package tn.tukhnanutha.rapports.domaine;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.rapports.domaine.Donnees.AlerteInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Audience;
import tn.tukhnanutha.rapports.domaine.Donnees.CommandeInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Donnees.InterventionInfo;
import tn.tukhnanutha.rapports.domaine.Periode.Tranche;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Énergie, alertes, commandes, interventions, audience, périodes et périmètre par filiale. */
class CalculsTest {

    private static final Instant T0 = Instant.parse("2026-10-30T08:00:00Z");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final List<Tranche> DEUX_HEURES = List.of(new Tranche("08h", T0, T0.plusSeconds(3600)),
            new Tranche("09h", T0.plusSeconds(3600), T0.plusSeconds(7200)));

    @Test
    void energieTotauxEvolutionEtVilles() {
        var horaires = List.of(
                new Horaire("A", T0, 1500, 500, 800, 0, 1, 0, 0),
                new Horaire("A", T0.plusSeconds(3600), 1000, 0, 700, 0, 1, 0, 0),
                new Horaire("B", T0, 0, 2000, 3000, 0, 1, 0, 0));
        var r = CalculEnergie.calculer(horaires, DEUX_HEURES, Map.of("A", "Sousse", "B", "Tunis"));
        assertEquals(2.5, r.solaireKwh());
        assertEquals(2.5, r.eolienKwh());
        assertEquals(5.0, r.productionKwh());
        assertEquals(4.5, r.consommationKwh());
        assertEquals(0.5, r.bilanKwh());
        assertEquals(1.5, r.evolution().get(0).solaireKwh());
        assertEquals(0.7, r.evolution().get(1).consommationKwh());
        assertEquals(List.of("Sousse", "Tunis"), r.parVille().stream().map(CalculEnergie.EnergieVille::ville).toList());
        assertEquals(-1.0, r.parVille().get(1).bilanKwh(), "Tunis consomme plus qu'elle ne produit");
    }

    @Test
    void alertesParSeveriteFilialeEtDelais() {
        var alertes = List.of(
                new AlerteInfo(1, "A", "ECRAN_ACTIF", "MAJEURE", T0, T0.plusSeconds(600), T0.plusSeconds(1800)),
                new AlerteInfo(2, "B", "BATTERIE_PCT", "CRITIQUE", T0.plusSeconds(4000), T0.plusSeconds(4000 + 1200), null),
                new AlerteInfo(3, "B", "HORS_LIGNE", "CRITIQUE", T0.plusSeconds(4100), null, null));
        var r = CalculAlertes.calculer(alertes, DEUX_HEURES, null);
        assertEquals(3, r.total());
        assertEquals(Map.of("CRITIQUE", 2, "MAJEURE", 1, "MINEURE", 0), r.parSeverite());
        assertEquals(Map.of("TPUB", 1, "AEROLINK", 1, "ANEO", 0, "SPH_AIR", 1, "AXGEN", 1), r.parFiliale(),
                "une alerte batterie compte pour SPH_AIR et pour AXGEN");
        assertEquals(15.0, r.delaiMoyenAcquittementMin(), "(10 + 20) / 2");
        assertEquals(30.0, r.delaiMoyenResolutionMin());
        assertEquals(List.of(1.0, 2.0), r.evolution().stream().map(Point::valeur).toList());

        assertEquals(Map.of("AXGEN", 1), CalculAlertes.calculer(alertes.subList(1, 2), DEUX_HEURES, Filiale.AXGEN).parFiliale(),
                "un responsable ne voit que la ligne de sa filiale");
        assertNull(CalculAlertes.calculer(List.of(), DEUX_HEURES, null).delaiMoyenAcquittementMin());
    }

    @Test
    void tauxDeReussiteDesCommandesParType() {
        var r = CalculCommandes.calculer(List.of(
                new CommandeInfo(1, "A", "REDEMARRER_COEUR", "EXECUTEE"),
                new CommandeInfo(2, "A", "REDEMARRER_COEUR", "ECHOUEE"),
                new CommandeInfo(3, "B", "MODE_ECONOMIE", "EXPIREE"),
                new CommandeInfo(4, "B", "MODE_ECONOMIE", "ENVOYEE")));
        assertEquals(4, r.total());
        assertEquals(3, r.terminees(), "une commande en cours ne compte pas dans le taux");
        assertEquals(33.3, r.tauxReussite());
        var redemarrer = r.parType().get(0);
        assertEquals(50.0, redemarrer.tauxReussite());
        var economie = r.parType().get(1);
        assertEquals(0.0, economie.tauxReussite());
        assertEquals(1, economie.enCours());
        assertNull(r.parType().get(2).tauxReussite(), "aucun changement de contenu : pas de taux");
    }

    @Test
    void interventionsParTechnicienEtDelai() {
        var r = CalculInterventions.calculer(List.of(
                new InterventionInfo(1, "A", "ECRAN_ACTIF", "technicien", "Tarek Technicien", "TERMINEE", T0, T0.plusSeconds(3 * 3600)),
                new InterventionInfo(2, "A", null, "technicien", "Tarek Technicien", "TERMINEE", T0, T0.plusSeconds(3600)),
                new InterventionInfo(3, "B", "BATTERIE_PCT", null, null, "PLANIFIEE", T0, null)));
        assertEquals(3, r.total());
        assertEquals(2, r.parStatut().get("TERMINEE"));
        assertEquals(2.0, r.delaiMoyenResolutionH());
        assertEquals("Tarek Technicien", r.parTechnicien().get(0).nom());
        assertEquals(2, r.parTechnicien().get(0).terminees());
        assertEquals("(non assignée)", r.parTechnicien().get(1).technicien());
        assertNull(r.parTechnicien().get(1).delaiMoyenResolutionH());
    }

    @Test
    void audienceSimultaneeParVilleEtParHeure() {
        var horaires = List.of(new Horaire("A", T0, 0, 0, 0, 100, 10, 0, 0), new Horaire("B", T0, 0, 0, 0, 40, 10, 0, 0),
                new Horaire("C", T0, 0, 0, 0, 60, 20, 0, 0));
        var audiences = List.of(new Audience("A", 12, 300, 10), new Audience("B", 12, 50, 5), new Audience("A", 3, 0, 4));
        var r = CalculAudience.calculer(horaires, audiences, Map.of("A", "Sousse", "B", "Sousse", "C", "Tunis"));
        assertEquals(17.0, r.moyenneSimultanee(), "10 + 4 + 3 utilisateurs connectés en moyenne");
        assertEquals(List.of(new Point("Sousse", 14.0), new Point("Tunis", 3.0)), r.parVille());
        assertEquals(24, r.parHeure().size());
        assertEquals(new Point("12h", 40.0), r.parHeure().get(12), "30 sur A + 10 sur B à midi (simulé)");
        assertEquals(0.0, r.parHeure().get(3).valeur());
        assertNull(r.parHeure().get(20).valeur(), "aucune mesure à 20 h");
    }

    @Test
    void periodes() {
        Instant maintenant = Instant.parse("2026-10-30T12:30:00Z"); // 13h30 à Tunis
        var aujourdhui = Periode.AUJOURDHUI.calculer(null, null, maintenant, TUNIS);
        assertEquals(Instant.parse("2026-10-29T23:00:00Z"), aujourdhui.debut(), "minuit à Tunis");
        assertEquals(14, aujourdhui.tranches().size(), "00h à 13h");
        assertEquals("13h", aujourdhui.tranches().get(13).libelle());

        var semaine = Periode.SEPT_JOURS.calculer(null, null, maintenant, TUNIS);
        assertEquals(7, semaine.tranches().size());
        assertEquals("24/10", semaine.tranches().get(0).libelle());
        assertEquals("7 derniers jours (24/10/2026 au 30/10/2026)", semaine.libelle());

        var libre = Periode.PERSONNALISEE.calculer(LocalDate.parse("2026-10-01"), LocalDate.parse("2026-10-03"), maintenant, TUNIS);
        assertEquals(3, libre.tranches().size());
        assertEquals("Du 01/10/2026 au 03/10/2026", libre.libelle());
        assertThrows(IllegalArgumentException.class, () -> Periode.PERSONNALISEE.calculer(null, null, maintenant, TUNIS));
        assertThrows(IllegalArgumentException.class, () -> Periode.PERSONNALISEE.calculer(
                LocalDate.parse("2026-10-05"), LocalDate.parse("2026-10-01"), maintenant, TUNIS));
        assertThrows(IllegalArgumentException.class, () -> Periode.PERSONNALISEE.calculer(
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-10-01"), maintenant, TUNIS));
    }

    @Test
    void perimetreParFiliale() {
        assertEquals(java.util.EnumSet.of(Section.ALERTES, Section.DISPONIBILITE_ECRANS, Section.AUDIENCE, Section.INTERVENTIONS, Section.INCIDENTS),
                PerimetreRapports.filiale(Filiale.TPUB).sections());
        assertEquals(java.util.EnumSet.of(Section.ALERTES, Section.DISPONIBILITE_RESEAU, Section.AUDIENCE, Section.INTERVENTIONS, Section.INCIDENTS),
                PerimetreRapports.filiale(Filiale.AEROLINK).sections());
        assertEquals(java.util.EnumSet.of(Section.ALERTES, Section.ENERGIE, Section.INTERVENTIONS, Section.INCIDENTS),
                PerimetreRapports.filiale(Filiale.SPH_AIR).sections());
        assertEquals(java.util.EnumSet.of(Section.ALERTES, Section.COMMANDES, Section.INTERVENTIONS, Section.INCIDENTS),
                PerimetreRapports.filiale(Filiale.TPOT).sections(), "TPOT : exploitation");
        assertTrue(PerimetreRapports.filiale(Filiale.TPOT).inclutMetrique("CONSOMMATION_W"));
        assertTrue(PerimetreRapports.filiale(Filiale.ANEO).inclutMetrique("TEMPERATURE_C"));
        assertTrue(PerimetreRapports.filiale(Filiale.TDC).sections().isEmpty());
        assertTrue(PerimetreRapports.filiale(Filiale.AEROLINK).inclutMetrique("HORS_LIGNE"));
        assertFalse(PerimetreRapports.filiale(Filiale.AEROLINK).inclutMetrique("BATTERIE_PCT"));
        assertTrue(PerimetreRapports.TOUT.inclutMetrique("BATTERIE_PCT"));
    }
}
