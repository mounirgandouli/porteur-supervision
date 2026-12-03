package tn.tukhnanutha.simulateur.modele;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ParcSimuleTest {

    private final Random r = new Random(1);

    private static FichePorteur fiche(String code, TypePorteur type, String ville, double lat, double lng, String statut) {
        return new FichePorteur(code, type, ville, lat, lng, statut);
    }

    @Test
    void unPorteurPlanifieOuEnServiceEstSimuleMaisPasUnPorteurRetire() {
        ParcSimule parc = new ParcSimule();
        var bilan = parc.synchroniser(List.of(
                fiche("TN-SOU-002", TypePorteur.B, "Sousse", 35.8, 10.6, "PLANIFIE"),
                fiche("TN-SOU-001", TypePorteur.A, "Sousse", 35.8, 10.6, "EN_SERVICE"),
                fiche("TN-SOU-003", TypePorteur.C, "Sousse", 35.8, 10.6, "EN_MAINTENANCE"),
                fiche("TN-SOU-004", TypePorteur.C, "Sousse", 35.8, 10.6, "RETIRE")), r);

        assertEquals(new ParcSimule.Bilan(3, 0, 0), bilan);
        assertEquals(List.of("TN-SOU-001", "TN-SOU-002", "TN-SOU-003"),
                parc.porteurs().stream().map(PorteurVirtuel::code).toList(), "trié par code");
    }

    @Test
    void unPorteurRetireOuSupprimeNEstPlusSimule() {
        ParcSimule parc = new ParcSimule();
        parc.synchroniser(List.of(
                fiche("TN-SOU-001", TypePorteur.A, "Sousse", 35.8, 10.6, "EN_SERVICE"),
                fiche("TN-SOU-002", TypePorteur.B, "Sousse", 35.8, 10.6, "PLANIFIE")), r);

        var bilan = parc.synchroniser(List.of(
                fiche("TN-SOU-001", TypePorteur.A, "Sousse", 35.8, 10.6, "RETIRE")), r);

        assertEquals(new ParcSimule.Bilan(0, 2, 0), bilan);
        assertEquals(0, parc.taille());
    }

    @Test
    void unDeplacementEstRepercuteSansPerdreLaBatterie() {
        ParcSimule parc = new ParcSimule();
        parc.synchroniser(List.of(fiche("TN-SOU-001", TypePorteur.A, "Sousse", 35.8, 10.6, "EN_SERVICE")), r);
        PorteurVirtuel avant = parc.porteurs().get(0);
        double batterie = avant.batteriePct();

        var bilan = parc.synchroniser(List.of(fiche("TN-SOU-001", TypePorteur.A, "Monastir", 35.76, 10.81, "EN_SERVICE")), r);

        assertEquals(new ParcSimule.Bilan(0, 0, 1), bilan);
        PorteurVirtuel apres = parc.porteurs().get(0);
        assertSame(avant, apres, "même Porteur virtuel");
        assertEquals("Monastir", apres.ville());
        assertEquals(10.81, apres.longitude());
        assertEquals(batterie, apres.batteriePct());
    }

    @Test
    void unChangementDeTypeGardeLeNiveauDeCharge() {
        ParcSimule parc = new ParcSimule();
        parc.synchroniser(List.of(fiche("TN-SOU-001", TypePorteur.A, "Sousse", 35.8, 10.6, "EN_SERVICE")), r);
        double batterie = parc.porteurs().get(0).batteriePct();

        parc.synchroniser(List.of(fiche("TN-SOU-001", TypePorteur.D, "Sousse", 35.8, 10.6, "EN_SERVICE")), r);

        PorteurVirtuel apres = parc.porteurs().get(0);
        assertEquals(TypePorteur.D, apres.type());
        assertEquals(batterie, apres.batteriePct(), 1e-9);
    }

    @Test
    void unRegistreInchangeNeModifieRien() {
        ParcSimule parc = new ParcSimule();
        var fiches = List.of(fiche("TN-SOU-001", TypePorteur.A, "Sousse", 35.8, 10.6, "EN_SERVICE"));
        parc.synchroniser(fiches, r);
        assertFalse(parc.synchroniser(fiches, r).aChange());
    }
}
