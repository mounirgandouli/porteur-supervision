package tn.tukhnanutha.simulateur.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tn.tukhnanutha.simulateur.MoteurSimulation;
import tn.tukhnanutha.simulateur.config.MqttProperties;
import tn.tukhnanutha.simulateur.config.SimulateurProperties;
import tn.tukhnanutha.simulateur.modele.FichePorteur;
import tn.tukhnanutha.simulateur.modele.Panne;
import tn.tukhnanutha.simulateur.modele.TypePorteur;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Réception d'une commande par un Porteur virtuel : accusés, délai, effet, échecs. */
class ExecutionCommandesTest {

    private final List<String> accuses = new ArrayList<>();
    private final List<Long> delais = new ArrayList<>();

    private MoteurSimulation moteur(double probabiliteEchec) {
        var mqtt = new MqttProperties("tcp://nulle-part:1883", "test", "t/{code}", "simulateur/pannes",
                "porteurs/+/commandes", "porteurs/{code}/commandes/ack", 1);
        var moteur = new MoteurSimulation(new SimulateurProperties(24, 5000, 288, 8, 0, true, 2026, probabiliteEchec, 3000),
                new PublicateurMqtt(mqtt, new ObjectMapper()));
        moteur.appliquerRegistre(List.of(
                new FichePorteur("TN-SOU-001", TypePorteur.B, "Sousse", 35.8, 10.6, "EN_SERVICE"),
                new FichePorteur("TN-SOU-002", TypePorteur.D, "Sousse", 35.8, 10.6, "EN_SERVICE")));
        return moteur;
    }

    /** Exécution immédiate (le délai demandé est seulement noté). */
    private ExecutionCommandes execution(MoteurSimulation moteur) {
        return new ExecutionCommandes(moteur, (delai, tache) -> {
            delais.add(delai);
            tache.run();
        }, 3000);
    }

    private void envoyer(ExecutionCommandes ex, String code, String type, Map<String, Object> parametres) {
        ex.recevoir(code, new CommandeRecue(7L, type, parametres),
                (c, a) -> accuses.add(c + " " + a.commandeId() + " " + a.statut() + " : " + a.message()));
    }

    @Test
    void redemarrerLEcranReparLaPanneApresLeDelaiDeRedemarrage() {
        MoteurSimulation moteur = moteur(0);
        moteur.forcerPanne("TN-SOU-001", Panne.ECRAN, 20);

        envoyer(execution(moteur), "TN-SOU-001", "REDEMARRER_COEUR", Map.of("coeur", "ECRAN"));

        assertEquals(List.of("TN-SOU-001 7 ACCUSEE : Commande reçue",
                "TN-SOU-001 7 EXECUTEE : Écran redémarré : panne réparée"), accuses);
        assertEquals(List.of(3000L), delais, "un redémarrage prend la durée configurée");
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void lesAutresCommandesSontRapides() {
        MoteurSimulation moteur = moteur(0);
        envoyer(execution(moteur), "TN-SOU-001", "MODE_ECONOMIE", Map.of("actif", true));
        assertEquals(List.of(500L), delais);
        assertTrue(accuses.get(1).endsWith("EXECUTEE : Mode économie activé"));
    }

    @Test
    void unPorteurEnPanneReseauNeRepondPas() {
        MoteurSimulation moteur = moteur(0);
        moteur.forcerPanne("TN-SOU-001", Panne.RESEAU, 20);
        envoyer(execution(moteur), "TN-SOU-001", "REDEMARRER_COEUR", Map.of("coeur", "ROUTEUR"));
        assertEquals(List.of(), accuses, "la commande expirera côté service");
    }

    @Test
    void unPorteurNonSimuleEchoueToutDeSuite() {
        envoyer(execution(moteur(0)), "TN-INCONNU", "MODE_ECONOMIE", Map.of("actif", true));
        assertEquals(List.of("TN-INCONNU 7 ECHOUEE : Porteur non simulé"), accuses);
    }

    @Test
    void uneCommandeImpossiblePourLeTypeEchoue() {
        envoyer(execution(moteur(0)), "TN-SOU-002", "CHANGER_CONTENU_ECRAN", Map.of("contenuId", "promo"));
        assertEquals("TN-SOU-002 7 ECHOUEE : Le type D n'a pas d'écran", accuses.get(1));
    }

    @Test
    void unRedemarrageNeRepareJamaisUnePanneBatterie() {
        MoteurSimulation moteur = moteur(0);
        moteur.forcerPanne("TN-SOU-001", Panne.BATTERIE, 20);
        envoyer(execution(moteur), "TN-SOU-001", "REDEMARRER_COEUR", Map.of("coeur", "ECRAN"));
        assertEquals("TN-SOU-001 7 ECHOUEE : Redémarrage sans effet : batterie défectueuse, intervention sur site nécessaire",
                accuses.get(1));
        assertEquals(Panne.BATTERIE, moteur.panneDe("TN-SOU-001"));

        assertTrue(moteur.terminerIntervention("TN-SOU-001", 3L), "seule une intervention terminée la répare");
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"));
        assertFalse(moteur.terminerIntervention("TN-INCONNU", 4L));
    }

    @Test
    void lesEchecsAleatoiresDonnentEchouee() {
        envoyer(execution(moteur(1)), "TN-SOU-001", "MODE_ECONOMIE", Map.of("actif", true));
        assertTrue(accuses.get(1).contains("ECHOUEE : Échec simulé"), accuses.get(1));
    }
}
