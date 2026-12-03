package tn.tukhnanutha.rapports.domaine;

import org.junit.jupiter.api.Test;
import tn.tukhnanutha.rapports.domaine.CalculIncidents.Respect;
import tn.tukhnanutha.rapports.domaine.Donnees.IncidentInfo;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalculIncidentsTest {

    private static final Instant T0 = Instant.parse("2026-10-30T10:00:00Z");
    private static final Instant MAINTENANT = Instant.parse("2026-10-30T12:00:00Z");

    private static Instant apres(int minutes) {
        return T0.plusSeconds(60L * minutes);
    }

    /** Incident de priorité HAUTE (acquittement 30 min, résolution 8 h) ouvert à T0. */
    private static IncidentInfo incident(long id, String priorite, Instant acquitte, Instant resolu, boolean ackManque,
                                         boolean resManquee, String escalade, Set<String> metriques, Set<String> techniciens) {
        return new IncidentInfo(id, "INC-" + id, "TN-SOU-001", priorite, resolu != null ? "RESOLU" : "OUVERT", T0, T0,
                apres(30), apres(480), acquitte, resolu, ackManque, resManquee, escalade, metriques, techniciens);
    }

    @Test
    void respectEnCoursOuManque() {
        IncidentInfo ok = incident(1, "HAUTE", apres(10), apres(100), false, false, null, Set.of(), Set.of());
        IncidentInfo tard = incident(2, "HAUTE", apres(45), apres(100), true, false, null, Set.of(), Set.of());
        IncidentInfo pasEncoreAcquitte = incident(3, "HAUTE", null, null, false, false, null, Set.of(), Set.of());
        assertEquals(Respect.RESPECTE, CalculIncidents.acquittement(ok, MAINTENANT));
        assertEquals(Respect.MANQUE, CalculIncidents.acquittement(tard, MAINTENANT));
        // échéance à 10h30, il est 12h00 : dépassée sans acquittement
        assertEquals(Respect.MANQUE, CalculIncidents.acquittement(pasEncoreAcquitte, MAINTENANT));
        // 10h20 : encore dans le délai
        assertEquals(Respect.EN_COURS, CalculIncidents.acquittement(pasEncoreAcquitte, apres(20)));
        assertEquals(Respect.RESPECTE, CalculIncidents.resolution(ok, MAINTENANT));
        assertEquals(Respect.EN_COURS, CalculIncidents.resolution(pasEncoreAcquitte, MAINTENANT));
        assertEquals(Respect.MANQUE, CalculIncidents.resolution(pasEncoreAcquitte, apres(481)));
        // dépassement passé d'un incident rouvert : reste acquis même s'il est maintenant résolu
        assertEquals(Respect.MANQUE, CalculIncidents.resolution(
                incident(4, "HAUTE", apres(5), apres(50), false, true, null, Set.of(), Set.of()), MAINTENANT));
    }

    @Test
    void tauxEtDelaisMoyens() {
        List<IncidentInfo> liste = List.of(
                incident(1, "CRITIQUE", apres(10), apres(100), false, false, null, Set.of("BATTERIE_PCT"), Set.of("technicien")),
                incident(2, "CRITIQUE", apres(50), apres(200), true, false, "ESCALADE_1", Set.of("BATTERIE_PCT"), Set.of("technicien")),
                incident(3, "HAUTE", null, null, false, false, "ESCALADE_2", Set.of("ECRAN_ACTIF"), Set.of()),
                incident(4, "MOYENNE", apres(20), null, false, false, null, Set.of("DEBIT_MBPS"), Set.of("autre")));
        CalculIncidents.Resultat r = CalculIncidents.calculer(liste, MAINTENANT, true);

        CalculIncidents.Ligne g = r.global();
        assertEquals(4, g.total());
        // acquittement : 1 et 4 respectés, 2 et 3 manqués -> 50 %
        assertEquals(2, g.acquittementsRespectes());
        assertEquals(2, g.acquittementsManques());
        assertEquals(50.0, g.tauxAcquittement());
        // résolution : 1 respectée, 2 respectée (résolue, pas de dépassement), 3 et 4 en cours à 12h00 (échéance 18h)
        assertEquals(2, g.resolutionsRespectees());
        assertEquals(0, g.resolutionsManquees());
        assertEquals(100.0, g.tauxResolution());
        // délais moyens d'acquittement : (10 + 50 + 20) / 3 = 26,7 min ; de résolution : (100 + 200) / 2 = 150 min
        assertEquals(26.7, g.delaiMoyenAcquittementMin());
        assertEquals(150.0, g.delaiMoyenResolutionMin());
        assertEquals(2, g.escalades1());
        assertEquals(1, g.escalades2());

        assertEquals(List.of("CRITIQUE", "HAUTE", "MOYENNE", "BASSE"), r.parPriorite().stream().map(CalculIncidents.Ligne::cle).toList());
        assertEquals(2, r.parPriorite().get(0).total());
        assertEquals(50.0, r.parPriorite().get(0).tauxAcquittement());
        assertEquals(0, r.parPriorite().get(3).total());
        assertNull(r.parPriorite().get(3).tauxAcquittement(), "aucune donnée : pas de taux");
        assertNull(r.parPriorite().get(3).delaiMoyenAcquittementMin());
    }

    @Test
    void parFilialeEtParTechnicien() {
        List<IncidentInfo> liste = List.of(
                incident(1, "CRITIQUE", apres(10), apres(100), false, false, null, Set.of("BATTERIE_PCT"), Set.of("technicien")),
                incident(2, "CRITIQUE", apres(50), apres(200), true, false, null, Set.of("BATTERIE_PCT", "ECRAN_ACTIF"), Set.of("technicien", "autre")),
                incident(3, "HAUTE", null, null, false, false, null, Set.of("ECRAN_ACTIF"), Set.of()));
        CalculIncidents.Resultat r = CalculIncidents.calculer(liste, MAINTENANT, true);

        // batterie : SPH_AIR et AXGEN (1 et 2) ; écran : TPUB (2 et 3) ; TPOT et TDC n'ont pas de ligne propre
        assertEquals(List.of("TPUB", "SPH_AIR", "AXGEN"), r.parFiliale().stream()
                .map(CalculIncidents.Ligne::cle).sorted(java.util.Comparator.comparingInt(
                        c -> List.of("TPUB", "SPH_AIR", "AXGEN").indexOf(c))).toList());
        assertEquals(2, ligne(r.parFiliale(), "TPUB").total());
        assertEquals(2, ligne(r.parFiliale(), "SPH_AIR").total());
        assertEquals(50.0, ligne(r.parFiliale(), "SPH_AIR").tauxAcquittement());

        assertNotNull(r.parTechnicien());
        assertEquals(2, ligne(r.parTechnicien(), "technicien").total());
        assertEquals(1, ligne(r.parTechnicien(), "autre").total());
        assertEquals("technicien", r.parTechnicien().get(0).cle(), "le plus sollicité en tête");
    }

    @Test
    void sansDroitSurLesTechniciensLaVentilationEstAbsente() {
        CalculIncidents.Resultat r = CalculIncidents.calculer(List.of(), MAINTENANT, false);
        assertNull(r.parTechnicien());
        assertEquals("Aucun incident sur la période.", r.synthese());
    }

    @Test
    void laSyntheseEstEnFrancais() {
        List<IncidentInfo> liste = List.of(
                incident(1, "CRITIQUE", apres(10), apres(100), false, false, null, Set.of("BATTERIE_PCT"), Set.of()),
                incident(2, "CRITIQUE", apres(50), apres(200), true, false, "ESCALADE_2", Set.of("BATTERIE_PCT"), Set.of()));
        String s = CalculIncidents.calculer(liste, MAINTENANT, false).synthese();
        assertEquals("2 incidents sur la période : 50 % des acquittements dans le délai et 100 % des résolutions dans le délai"
                + " ; 1 incident escaladé (dont 1 jusqu'à la Direction).", s);
        assertTrue(CalculIncidents.calculer(List.of(liste.get(0)), MAINTENANT, false).synthese().endsWith("aucun incident escaladé."));
    }

    private static CalculIncidents.Ligne ligne(List<CalculIncidents.Ligne> lignes, String cle) {
        return lignes.stream().filter(l -> l.cle().equals(cle)).findFirst().orElseThrow();
    }
}
