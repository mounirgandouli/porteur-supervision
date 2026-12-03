package tn.tukhnanutha.simulateur.modele;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.simulateur.mqtt.SeveritePanne;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PorteurVirtuelTest {

    private static final Instant T = Instant.parse("2026-10-29T12:00:00Z");

    private PorteurVirtuel nouveau(TypePorteur type, double batterie) {
        return new PorteurVirtuel("TN-TST-001", type, "Test", 36.8, 10.1, batterie, new Random(42));
    }

    @Test
    void deuxPannesDeDureesDifferentesExpirentChacuneALeurTour() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 80);
        p.forcerPanne(Panne.ECRAN, 2, SeveritePanne.MOYENNE);
        p.forcerPanne(Panne.RESEAU, 4, SeveritePanne.LEGERE);
        assertEquals(java.util.Set.of("ECRAN", "RESEAU"), p.pannesSimulees());
        Random r = new Random(3);
        for (int i = 0; i < 2; i++) p.avancer(5, T, 12.0, r, 0);
        assertEquals(java.util.Set.of("RESEAU"), p.pannesSimulees(), "ECRAN a expiré, RESEAU continue");
        for (int i = 0; i < 2; i++) p.avancer(5, T, 12.0, r, 0);
        assertEquals(java.util.Set.of(), p.pannesSimulees());
    }

    @Test
    void laBatterieSeChargeEnPleinSoleil() {
        PorteurVirtuel p = nouveau(TypePorteur.C, 50);
        Random r = new Random(1);
        for (int i = 0; i < 12; i++) {
            p.avancer(300, T, 12.0, r, 0);
        }
        assertTrue(p.batteriePct() > 50, "la batterie devrait monter à midi : " + p.batteriePct());
    }

    @Test
    void laBatterieSeDechargeLaNuit() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 50);
        Random r = new Random(1);
        double avant = p.batteriePct();
        for (int i = 0; i < 12; i++) {
            p.avancer(300, T, 2.0, r, 0);
        }
        assertTrue(p.batteriePct() < avant, "la batterie devrait baisser la nuit");
    }

    @Test
    void laBatterieResteEntre0Et100() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 99);
        Random r = new Random(7);
        for (int i = 0; i < 2000; i++) {
            Optional<Telemetrie> t = p.avancer(600, T, (i % 48) / 2.0, r, 0.05);
            t.ifPresent(m -> {
                assertTrue(m.batteriePct() >= 0 && m.batteriePct() <= 100);
                assertTrue(m.utilisateursWifi() >= 0);
            });
        }
    }

    @Test
    void unePanneReseauNEnvoiePlusRien() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 80);
        p.forcerPanne(Panne.RESEAU, 3);
        assertTrue(p.avancer(5, T, 12, new Random(1), 0).isEmpty());
    }

    @Test
    void unePanneEcranEteintLEcran() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 80);
        p.forcerPanne(Panne.ECRAN, 3);
        Telemetrie t = p.avancer(5, T, 12, new Random(1), 0).orElseThrow();
        assertFalse(t.ecranActif());
    }

    @Test
    void laPanneSArreteApresSaDuree() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 80);
        p.forcerPanne(Panne.ECRAN, 2);
        Random r = new Random(1);
        p.avancer(5, T, 12, r, 0);
        p.avancer(5, T, 12, r, 0);
        assertEquals(Panne.AUCUNE, p.panne());
        assertTrue(p.avancer(5, T, 12, r, 0).orElseThrow().ecranActif());
    }

    @Test
    void unePanneBatterieForceeFaitChuterLaChargeA15PourCent() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 90);
        p.forcerPanne(Panne.BATTERIE, 20);
        assertEquals(15, p.batteriePct(), 1e-9);
        assertEquals(Panne.BATTERIE, p.panne());
        // effet visible dès le premier envoi : la batterie reste sous le seuil d'alerte de 20 %
        Telemetrie t = p.avancer(1440, T, 21, new Random(1), 0).orElseThrow();
        assertTrue(t.batteriePct() < 20, "batterie " + t.batteriePct());
    }

    @Test
    void enPanneBatterieLaChargeNeRemontePasMemeEnPleinSoleil() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 90);
        p.forcerPanne(Panne.BATTERIE, 20);
        Random r = new Random(3);
        double avant = p.batteriePct();
        for (int i = 0; i < 5; i++) {
            Telemetrie t = p.avancer(1440, T, 12.0, r, 0).orElseThrow();
            assertTrue(t.productionSolaireW() > 0, "les panneaux produisent toujours");
            assertTrue(p.batteriePct() <= avant, "la batterie ne doit pas se recharger : " + p.batteriePct());
            avant = p.batteriePct();
        }
        assertTrue(p.batteriePct() < 10, "sous le seuil critique après quelques envois : " + p.batteriePct());

        // réparée, elle se recharge de nouveau au soleil
        p.forcerPanne(Panne.AUCUNE, 0);
        p.avancer(1440, T, 12.0, r, 0);
        assertTrue(p.batteriePct() > avant, "recharge après réparation");
    }

    @Test
    void unePanneBatterieForceeNeRemontePasUneBatterieDejaPlusBasse() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 8);
        p.forcerPanne(Panne.BATTERIE, 20);
        assertEquals(8, p.batteriePct(), 1e-9);
    }

    @Test
    void aucuneRestaureTousLEtatSimuleDontLaBatterieA80Pct() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 90);
        p.forcerPanne(Panne.RESEAU, 20);
        assertTrue(p.avancer(5, T, 12, new Random(1), 0).isEmpty());

        p.forcerPanne(Panne.AUCUNE, 20);
        assertEquals(Panne.AUCUNE, p.panne());
        // « Restauration complète » : la batterie revient à 80 % (le contrat de PanneSimulee.AUCUNE).
        assertEquals(80.0, p.batteriePct(), 1e-9);
        assertTrue(p.avancer(5, T, 12, new Random(1), 0).isPresent());
    }

    @Test
    void leModeEconomieReduitLaConsommationEtApparaitDansLaTelemetrie() {
        PorteurVirtuel normal = nouveau(TypePorteur.A, 80);
        PorteurVirtuel econome = nouveau(TypePorteur.A, 80);
        econome.activerModeEconomie(true);

        Telemetrie tNormal = normal.avancer(5, T, 12, new Random(1), 0).orElseThrow();
        Telemetrie tEconome = econome.avancer(5, T, 12, new Random(1), 0).orElseThrow();

        assertTrue(tEconome.modeEconomie());
        assertFalse(tNormal.modeEconomie());
        // écran de type A : 180 W en plein jour, 40 % en mode économie ; base réduite de 20 %
        assertTrue(tNormal.consommationW() - tEconome.consommationW() > 100,
                tNormal.consommationW() + " W contre " + tEconome.consommationW() + " W");
    }

    @Test
    void leContenuEcranEstDansLaTelemetrieSaufPourUnTypeD() {
        PorteurVirtuel b = nouveau(TypePorteur.B, 80);
        assertEquals("campagne-standard", b.avancer(5, T, 12, new Random(1), 0).orElseThrow().contenuEcran());
        b.changerContenuEcran("promo-ramadan");
        assertEquals("promo-ramadan", b.avancer(5, T, 12, new Random(1), 0).orElseThrow().contenuEcran());

        PorteurVirtuel d = nouveau(TypePorteur.D, 80);
        assertNull(d.avancer(5, T, 12, new Random(1), 0).orElseThrow().contenuEcran());
        assertThrows(IllegalStateException.class, () -> d.changerContenuEcran("promo"));
    }

    @Test
    void redemarrerLEcranNeRepareQueLaPanneEcran() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 80);
        p.forcerPanne(Panne.ECRAN, 20);
        assertEquals("Écran redémarré : panne réparée", p.redemarrer(CoeurPorteur.ECRAN));
        assertEquals(Panne.AUCUNE, p.panne());

        p.forcerPanne(Panne.BATTERIE, 20);
        assertThrows(IllegalStateException.class, () -> p.redemarrer(CoeurPorteur.ECRAN));
        assertEquals(Panne.BATTERIE, p.panne(), "un redémarrage d'écran ne répare pas la batterie");
    }

    @Test
    void unePanneBatterieForceeNeSArretePasSeuleEtResisteAuRedemarrage() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 90);
        p.forcerPanne(Panne.BATTERIE, 2);
        for (int i = 0; i < 10; i++) {
            p.avancer(5, T, 12, new Random(i), 0);
        }
        assertEquals(Panne.BATTERIE, p.panne(), "la durée est ignorée : il faut une intervention");
        assertEquals("Redémarrage sans effet : batterie défectueuse, intervention sur site nécessaire",
                assertThrows(IllegalStateException.class, () -> p.redemarrer(CoeurPorteur.ROUTEUR)).getMessage());
        assertEquals(Panne.BATTERIE, p.panne());
    }

    @Test
    void lInterventionRemplaceLaBatterie() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 90);
        p.forcerPanne(Panne.BATTERIE, 20);
        assertEquals(15, p.batteriePct(), 1e-9);
        assertEquals("batterie remplacée (80 %)", p.reparerSurSite());
        assertEquals(Panne.AUCUNE, p.panne());
        assertEquals(80, p.batteriePct(), 1e-9);
        assertTrue(p.avancer(5, T, 12, new Random(1), 0).orElseThrow().batteriePct() > 20, "plus d'alerte batterie faible");
    }

    @Test
    void lInterventionReparAussiLesAutresPannesSansToucherALaBatterie() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 60);
        p.forcerPanne(Panne.ECRAN, 50);
        assertEquals("panne ECRAN réparée", p.reparerSurSite());
        assertEquals(Panne.AUCUNE, p.panne());
        assertEquals(60, p.batteriePct(), 1e-9);
    }

    @Test
    void unPorteurDeTypeDNAJamaisDEcran() {
        PorteurVirtuel p = nouveau(TypePorteur.D, 80);
        assertFalse(p.avancer(5, T, 12, new Random(1), 0).orElseThrow().ecranActif());
    }

    @Test
    void leGenerateurDonneDesCodesUniques() {
        List<PorteurVirtuel> parc = GenerateurParc.generer(40, new Random(3));
        assertEquals(40, parc.size());
        assertEquals(40, parc.stream().map(PorteurVirtuel::code).distinct().count());
        assertEquals("TN-TUN-001", parc.get(0).code());
    }

    @Test
    void leMessageContientLHeureSimulee() {
        PorteurVirtuel p = nouveau(TypePorteur.B, 80);
        assertEquals("14:30", p.avancer(5, T, 14.5, new Random(1), 0).orElseThrow().heureSimulee());
    }

    @Test
    void lHeureEstFormateeEnHeuresMinutes() {
        assertEquals("00:00", PorteurVirtuel.formaterHeure(0));
        assertEquals("08:05", PorteurVirtuel.formaterHeure(8 + 5 / 60.0));
        assertEquals("23:59", PorteurVirtuel.formaterHeure(23.999));
        assertEquals("00:00", PorteurVirtuel.formaterHeure(24));
    }

    /**
     * Avec l'accélération x288 de Docker un envoi couvre 24 minutes simulées (contre 5 à x60).
     * En moyenne sur plusieurs scénarios météo, le bilan d'une journée ne doit pas dépendre du pas
     * (sur un seul scénario la météo aléatoire masquerait la comparaison).
     */
    @Test
    void uneJourneeDonneLeMemeBilanAvecDesPasLongsOuCourts() {
        int nbScenarios = 50;
        for (TypePorteur type : TypePorteur.values()) {
            double pasCourts = 0;
            double pasLongs = 0;
            for (long graine = 0; graine < nbScenarios; graine++) {
                pasCourts += batterieApresUneJournee(type, 300, graine) / nbScenarios;
                pasLongs += batterieApresUneJournee(type, 1440, graine) / nbScenarios;
            }
            assertEquals(pasCourts, pasLongs, 3, type + " : " + pasCourts + " % contre " + pasLongs + " %");
        }
    }

    @Test
    void unPasLongNeFaitPasSauterLaBatterie() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 50);
        Random r = new Random(5);
        double heure = 0;
        double avant = p.batteriePct();
        for (int i = 0; i < 120; i++) {
            heure = (heure + 0.4) % 24;
            p.avancer(1440, T, heure, r, 0);
            double ecart = Math.abs(p.batteriePct() - avant);
            assertTrue(ecart < 15, "variation de " + ecart + " % en un seul envoi à " + heure + " h");
            avant = p.batteriePct();
        }
    }

    /** Part de 6 h avec 30 % de batterie et simule 24 h sans panne. */
    private static double batterieApresUneJournee(TypePorteur type, double pasSecondes, long graine) {
        PorteurVirtuel p = new PorteurVirtuel("TN-TST-001", type, "Test", 36.8, 10.1, 30, new Random(graine));
        Random r = new Random(graine + 1000);
        int nbPas = (int) Math.round(24 * 3600 / pasSecondes);
        double heure = 6;
        for (int i = 0; i < nbPas; i++) {
            heure = (heure + pasSecondes / 3600) % 24;
            p.avancer(pasSecondes, T, heure, r, 0);
        }
        return p.batteriePct();
    }

    @Test
    void facteurJourEstNulLaNuitEtMaximalAMidi() {
        assertEquals(0, PorteurVirtuel.facteurJour(3), 1e-9);
        assertEquals(1, PorteurVirtuel.facteurJour(12), 1e-9);
    }

    @Test
    void laDegradationLenteFaitBaisserLaChargeJusquALaBatterieFaible() {
        PorteurVirtuel sain = nouveau(TypePorteur.B, 80);
        PorteurVirtuel degrade = nouveau(TypePorteur.B, 80);
        degrade.forcerDegradation();
        Random r1 = new Random(3);
        Random r2 = new Random(3);
        double heure = 8;
        double minimum = 100;
        for (int i = 0; i < 60; i++) { // 24 h simulées, pas de 24 min (accélération x288)
            heure = (heure + 0.4) % 24;
            sain.avancer(1440, T, heure, r1, 0);
            degrade.avancer(1440, T, heure, r2, 0);
            minimum = Math.min(minimum, degrade.batteriePct());
        }
        assertTrue(degrade.batteriePct() < sain.batteriePct() - 30,
                "dégradée " + degrade.batteriePct() + " / saine " + sain.batteriePct());
        assertTrue(minimum < PorteurVirtuel.SEUIL_BATTERIE_FAIBLE_PCT, "la charge finit sous 20 % : " + minimum);
        assertTrue(degrade.pannesEnCours().contains("DEGRADATION_BATTERIE"));
        assertFalse(sain.pannesEnCours().contains("DEGRADATION_BATTERIE"));
    }

    @Test
    void lesPannesEnCoursServentDEtiquettes() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 50);
        assertEquals(java.util.Set.of(), p.pannesEnCours());
        p.forcerPanne(Panne.BATTERIE, 10);
        assertEquals(java.util.Set.of("BATTERIE", "BATTERIE_FAIBLE"), p.pannesEnCours(), "15 % après une panne forcée");
        p.forcerDegradation();
        assertTrue(p.pannesEnCours().contains("DEGRADATION_BATTERIE"));
        assertEquals("batterie remplacée (80 %)", p.reparerSurSite());
        assertEquals(java.util.Set.of(), p.pannesEnCours(), "réparation : plus de panne ni de dégradation");
    }

    @Test
    void lInterventionEnergieRepareLaDegradationSansToucherAuxAutresPannes() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 40);
        p.forcerPanne(Panne.ECRAN, 50);
        p.forcerDegradation();
        assertTrue(p.degradationEnCours());
        assertEquals("batterie remplacée (80 %)", p.reparerBatterieSurSite());
        assertFalse(p.degradationEnCours());
        assertEquals(80, p.batteriePct(), 1e-9);
        assertEquals(Panne.ECRAN, p.panne(), "la panne d'écran n'est pas concernée par un contrôle énergie");
    }

    @Test
    void lInterventionEnergieSansPanneBatterieNeChangeRien() {
        PorteurVirtuel p = nouveau(TypePorteur.A, 55);
        assertEquals("aucune panne de batterie en cours", p.reparerBatterieSurSite());
        assertEquals(55, p.batteriePct(), 1e-9);
    }
}
