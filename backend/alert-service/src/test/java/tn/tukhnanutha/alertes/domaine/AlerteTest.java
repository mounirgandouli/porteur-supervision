package tn.tukhnanutha.alertes.domaine;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class AlerteTest {

    private static final Instant T0 = Instant.parse("2026-10-29T10:00:00Z");
    private static final Instant T1 = Instant.parse("2026-10-29T10:05:00Z");

    private final RegleAlerte regle =
            new RegleAlerte("Batterie faible", Metrique.BATTERIE_PCT, Operateur.INFERIEUR, 20, Severite.MAJEURE, true);

    private Alerte nouvelle() {
        return new Alerte("TN-SOU-001", regle, 18, "Batterie faible : 18 % (seuil < 20 %)", T0);
    }

    @Test
    void cycleCompletOuverteAcquitteeResolueCloturee() {
        Alerte a = nouvelle();
        assertEquals(StatutAlerte.OUVERTE, a.getStatut());
        assertEquals(Severite.MAJEURE, a.getSeverite(), "sévérité recopiée de la règle");

        a.acquitter(T1);
        assertEquals(StatutAlerte.ACQUITTEE, a.getStatut());
        assertEquals(T1, a.getAcquitteeAt());

        a.resoudre(T1, true, "Retour dans les seuils (25 %)");
        assertEquals(StatutAlerte.RESOLUE, a.getStatut());
        assertTrue(a.isResolutionAutomatique());

        a.cloturer(T1);
        assertEquals(StatutAlerte.CLOTUREE, a.getStatut());
    }

    @Test
    void uneAlerteOuvertePeutEtreResolueSansAcquittement() {
        Alerte a = nouvelle();
        a.resoudre(T1, false, "Résolue par un opérateur");
        assertEquals(StatutAlerte.RESOLUE, a.getStatut());
        assertNull(a.getAcquitteeAt());
    }

    @Test
    void lesTransitionsInterditesSontRefusees() {
        Alerte a = nouvelle();
        assertThrows(OperationRefuseeException.class, () -> a.cloturer(T1), "pas de clôture d'une alerte ouverte");

        a.acquitter(T1);
        assertThrows(OperationRefuseeException.class, () -> a.acquitter(T1), "déjà acquittée");

        a.resoudre(T1, true, "ok");
        assertThrows(OperationRefuseeException.class, () -> a.acquitter(T1));
        assertThrows(OperationRefuseeException.class, () -> a.resoudre(T1, false, "encore"));
    }

    @Test
    void observerGardeLaValeurDeDeclenchement() {
        Alerte a = nouvelle();
        a.observer(12, T1);
        assertEquals(18, a.getValeurDeclenchement());
        assertEquals(12, a.getDerniereValeur());
        assertEquals(T1, a.getDerniereObservationAt());
    }
}
