package tn.tukhnanutha.rapports.domaine.espaces;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.rapports.domaine.Donnees.InterventionInfo;
import tn.tukhnanutha.rapports.domaine.Filiale;
import tn.tukhnanutha.rapports.domaine.Periode;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.AlerteEspace;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.EtatPorteur;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Etat;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Sens;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Tendance;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Espaces construits sur des données faites à la main : phrases, tendances, objectifs, règles métier. */
class EspacesTest {

    static final Instant MAINTENANT = Instant.parse("2026-10-30T12:00:00Z");
    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    static final Contexte.Reglages REGLAGES = new Contexte.Reglages(20, 5, Duration.ofSeconds(5),
            Map.of("A", 3000.0, "D", 1200.0), 98, 98, 20, 50, 0, 100, 95, 15, 90);

    static EtatPorteur ecran(String code, String ville, boolean allume, Instant eteintDepuis) {
        return new EtatPorteur(code, ville, "A", 36.8, 10.1, "EN_SERVICE", "EN_SERVICE", MAINTENANT.minusSeconds(5),
                70.0, 40.0, 5, allume, false, "campagne-standard", 22.0, 50.0, 10.0, 300.0, 200.0, eteintDepuis, null, null);
    }

    static Contexte contexte(Filiale f, List<EtatPorteur> porteurs, List<AlerteEspace> actives,
                             List<InterventionInfo> ouvertes) {
        Periode.Calculee p = Periode.AUJOURDHUI.calculer(null, null, MAINTENANT, TUNIS);
        return new Contexte(f, MAINTENANT, TUNIS, p, p.debut().minus(Duration.between(p.debut(), p.fin())), porteurs,
                List.of(), List.of(), List.of(), List.of(), List.of(), Map.of(), Map.of(), Map.of(), List.of(), List.of(),
                actives, List.of(), List.of(), List.of(), ouvertes, REGLAGES);
    }

    @Test
    void syntheseDesEcransCommeDansLExemple() {
        List<EtatPorteur> porteurs = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            porteurs.add(ecran("TN-TUN-%03d".formatted(i), "Tunis", true, null));
        }
        porteurs.add(ecran("TN-BIZ-003", "Bizerte", false, MAINTENANT.minus(Duration.ofMinutes(10))));
        InterventionInfo planifiee = new InterventionInfo(7, "TN-BIZ-003", "ECRAN_ACTIF", null, null, "PLANIFIEE",
                MAINTENANT.minusSeconds(300), null);

        EspaceDto e = Espaces.construire(contexte(Filiale.TPUB, porteurs, List.of(), List.of(planifiee)));

        assertEquals("25 écrans sur 26 fonctionnent.", e.synthese().get(0));
        assertEquals("TN-BIZ-003 (Bizerte) est éteint depuis 10 min, une intervention est planifiée.", e.synthese().get(1));
        assertEquals("25 sur 26", e.chiffres().get(0).texte());
        assertFalse(e.chiffres().get(0).atteint(), "25/26 = 96 % < 98 %");
        assertEquals(Etat.PROBLEME, e.carte().stream().filter(p -> p.code().equals("TN-BIZ-003")).findFirst().orElseThrow().etat());
        assertTrue(e.recommandation().startsWith("Aucune action"), "l'écran éteint a déjà une intervention");
    }

    @Test
    void unEcranEteintSansInterventionEstRecommande() {
        EspaceDto e = Espaces.construire(contexte(Filiale.TPUB,
                List.of(ecran("TN-SFX-001", "Sfax", false, MAINTENANT.minus(Duration.ofHours(2)))), List.of(), List.of()));
        assertEquals("TN-SFX-001 (Sfax) est éteint depuis 2 h, aucune intervention n'est encore prévue.", e.synthese().get(1));
        assertEquals("Planifier une intervention sur TN-SFX-001 : écran éteint sans intervention prévue.", e.recommandation());
    }

    @Test
    void lesAlertesOuvertesDepuisPlusDe15MinSontNonTraitees() {
        AlerteEspace recente = new AlerteEspace(1, "TN-TUN-001", "BATTERIE_PCT", "MAJEURE", "OUVERTE",
                MAINTENANT.minus(Duration.ofMinutes(14)), null, null);
        AlerteEspace ancienne = new AlerteEspace(2, "TN-TUN-002", "ECRAN_ACTIF", "MAJEURE", "OUVERTE",
                MAINTENANT.minus(Duration.ofMinutes(16)), null, null);
        AlerteEspace priseEnCharge = new AlerteEspace(3, "TN-TUN-003", "DEBIT_MBPS", "MINEURE", "ACQUITTEE",
                MAINTENANT.minus(Duration.ofHours(1)), MAINTENANT.minus(Duration.ofMinutes(50)), null);
        Contexte c = contexte(Filiale.TPOT, List.of(), List.of(recente, ancienne, priseEnCharge), List.of());

        assertEquals(List.of(ancienne), EspaceOperations.nonTraitees(c));
        EspaceDto e = Espaces.construire(c);
        assertEquals("1 sur 3", e.chiffres().get(0).texte());
        assertTrue(e.synthese().get(0).startsWith("3 alertes sont en cours, dont 1 en attente depuis plus de 15 min"));
    }

    @Test
    void tendancesEtObjectifs() {
        Chiffre hausse = Redaction.chiffre("x", "X", 99.0, "%", 95.0, Sens.HAUSSE, 98.0, "");
        assertEquals(Tendance.HAUSSE, hausse.tendance());
        assertTrue(hausse.atteint());
        assertEquals("au moins 98 %", hausse.objectifTexte());
        Chiffre delai = Redaction.chiffre("d", "D", 20.0, "min", 10.0, Sens.BAISSE, 15.0, "");
        assertEquals(Tendance.HAUSSE, delai.tendance());
        assertFalse(delai.atteint(), "un délai au-dessus de l'objectif n'est pas atteint");
        assertEquals(Tendance.STABLE, Redaction.tendance(97.6, 97.5));
        assertEquals(Tendance.INCONNUE, Redaction.tendance(97.6, null));
        assertNull(Redaction.chiffre("v", "V", null, "%", null, Sens.HAUSSE, 98.0, "").atteint());
        assertEquals("en hausse de 10 % par rapport à la période précédente", Redaction.evolution(110.0, 100.0));
    }

    @Test
    void lesPersonnesSeCompteNtEnEntiers() {
        assertEquals(462.0, Redaction.personnes(462.1));
        assertEquals(463.0, Redaction.personnes(462.5));
        assertNull(Redaction.personnes(null));
        Chiffre c = Redaction.chiffre("audience", "Personnes autour de vos écrans", Redaction.personnes(462.1), "", null,
                Sens.HAUSSE, null, "");
        assertEquals("462", c.texte(), "plus de « 462,1 »");
    }

    @Test
    void redactionDesDureesEtListes() {
        assertEquals("moins d'une minute", Redaction.duree(Duration.ofSeconds(30)));
        assertEquals("10 min", Redaction.duree(Duration.ofMinutes(10)));
        assertEquals("2 h 05", Redaction.duree(Duration.ofMinutes(125)));
        assertEquals("3 jours", Redaction.duree(Duration.ofHours(80)));
        assertEquals("A, B et C", Redaction.liste(List.of("A", "B", "C")));
        assertEquals("97,6", Redaction.nombre(97.56));
        assertEquals("Promotion Ramadan", Redaction.contenu("promo-ramadan"));
    }

    @Test
    void lAutonomieSuitLaCapaciteDuType() {
        EtatPorteur p = ecran("TN-TUN-001", "Tunis", true, null);
        // 3000 Wh × 70 % / 200 W = 10,5 h
        assertEquals(10.5, EspaceEnergie.autonomie(p, contexte(Filiale.SPH_AIR, List.of(p), List.of(), List.of())).orElseThrow());
    }
}
