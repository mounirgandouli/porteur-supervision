package tn.tukhnanutha.commandes.domaine;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/** Cycle de vie d'une commande, y compris accusés dans le désordre et expirations. */
class CommandeTest {

    private static final Instant T0 = Instant.parse("2026-10-30T10:00:00Z");
    private static final Duration ACCUSE = Duration.ofSeconds(30);
    private static final Duration EXECUTION = Duration.ofMinutes(2);

    private Commande nouvelle() {
        return new Commande("TN-SOU-001", TypeCommande.REDEMARRER_COEUR, "{\"coeur\":\"ECRAN\"}", "operateur", T0);
    }

    @Test
    void cycleNominal() {
        Commande c = nouvelle();
        assertEquals(StatutCommande.EN_ATTENTE, c.getStatut());
        assertTrue(c.marquerEnvoyee(T0.plusMillis(10)));
        assertTrue(c.accuser(T0.plusSeconds(1), "Commande reçue"));
        assertTrue(c.terminer(true, T0.plusSeconds(4), "Écran redémarré"));

        assertEquals(StatutCommande.EXECUTEE, c.getStatut());
        assertEquals(T0.plusMillis(10), c.getDateEnvoi());
        assertEquals(T0.plusSeconds(1), c.getDateAccuse());
        assertEquals(T0.plusSeconds(4), c.getDateFin());
        assertEquals("Écran redémarré", c.getMessage());
    }

    @Test
    void unAccuseArriveAvantQueLEnvoiSoitNoteNeFaitPasReculerLeStatut() {
        Commande c = nouvelle();
        assertTrue(c.accuser(T0.plusMillis(5), "Commande reçue"));
        assertFalse(c.marquerEnvoyee(T0.plusMillis(8)), "pas de retour à ENVOYEE");
        assertEquals(StatutCommande.ACCUSEE, c.getStatut());
        assertEquals(T0.plusMillis(8), c.getDateEnvoi(), "la date d'envoi est quand même notée");
    }

    @Test
    void unResultatSansAccuseVautAccuse() {
        Commande c = nouvelle();
        c.marquerEnvoyee(T0);
        assertTrue(c.terminer(false, T0.plusSeconds(2), "Échec simulé"));
        assertEquals(StatutCommande.ECHOUEE, c.getStatut());
        assertEquals(T0.plusSeconds(2), c.getDateAccuse());
    }

    @Test
    void uneCommandeTermineeNeChangePlus() {
        Commande c = nouvelle();
        c.marquerEnvoyee(T0);
        c.terminer(true, T0.plusSeconds(3), "ok");
        assertFalse(c.accuser(T0.plusSeconds(4), "en double"));
        assertFalse(c.terminer(false, T0.plusSeconds(5), "contradictoire"));
        assertFalse(c.expirerSiEnRetard(T0.plusSeconds(600), ACCUSE, EXECUTION));
        assertEquals(StatutCommande.EXECUTEE, c.getStatut());
        assertEquals("ok", c.getMessage());
    }

    @Test
    void expireSansAccuseApres30Secondes() {
        Commande c = nouvelle();
        c.marquerEnvoyee(T0);
        assertFalse(c.expirerSiEnRetard(T0.plusSeconds(29), ACCUSE, EXECUTION));
        assertTrue(c.expirerSiEnRetard(T0.plusSeconds(30), ACCUSE, EXECUTION));
        assertEquals(StatutCommande.EXPIREE, c.getStatut());
        assertEquals("Aucun accusé du Porteur sous 30 s", c.getMessage());
        assertFalse(c.accuser(T0.plusSeconds(31), "trop tard"), "un accusé tardif est ignoré");
    }

    @Test
    void uneCommandeAccuseeAttendSonResultatPlusLongtemps() {
        Commande c = nouvelle();
        c.marquerEnvoyee(T0);
        c.accuser(T0.plusSeconds(1), "reçue");
        assertFalse(c.expirerSiEnRetard(T0.plusSeconds(60), ACCUSE, EXECUTION), "l'accusé est arrivé à temps");
        assertTrue(c.expirerSiEnRetard(T0.plusSeconds(121), ACCUSE, EXECUTION));
        assertTrue(c.getMessage().startsWith("Aucun résultat du Porteur"));
    }

    @Test
    void unEchecDEnvoiTermineLaCommande() {
        Commande c = nouvelle();
        assertTrue(c.echouerEnvoi(T0, "Envoi impossible : broker non connecté"));
        assertEquals(StatutCommande.ECHOUEE, c.getStatut());
        assertFalse(c.marquerEnvoyee(T0));
        assertEquals(StatutCommande.ECHOUEE, c.getStatut());
    }
}
