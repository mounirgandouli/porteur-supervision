package tn.tukhnanutha.simulateur.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.tukhnanutha.simulateur.MoteurSimulation;
import tn.tukhnanutha.simulateur.config.MqttProperties;
import tn.tukhnanutha.simulateur.config.SimulateurProperties;
import tn.tukhnanutha.simulateur.modele.FichePorteur;
import tn.tukhnanutha.simulateur.modele.Panne;
import tn.tukhnanutha.simulateur.modele.TypePorteur;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Commandes reçues sur « simulateur/pannes », sans broker : on appelle traiter() directement. */
class AbonnePannesTest {

    private MoteurSimulation moteur;
    private AbonnePannes abonne;

    @BeforeEach
    void preparer() {
        var mqtt = new MqttProperties("tcp://nulle-part:1883", "test", "t/{code}", "simulateur/pannes", "porteurs/+/commandes", "porteurs/{code}/commandes/ack", 1);
        moteur = new MoteurSimulation(new SimulateurProperties(24, 5000, 288, 8, 0, true, 2026, 0, 0),
                new PublicateurMqtt(mqtt, new ObjectMapper()));
        moteur.appliquerRegistre(List.of(
                new FichePorteur("TN-SOU-001", TypePorteur.B, "Sousse", 35.8, 10.6, "EN_SERVICE"),
                new FichePorteur("TN-SOU-002", TypePorteur.D, "Sousse", 35.8, 10.6, "EN_SERVICE")));
        abonne = new AbonnePannes(mqtt, moteur, new ObjectMapper());
    }

    private void recevoir(String json) {
        abonne.traiter(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void uneCommandeValideForceLaPanne() {
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"BATTERIE\",\"dureeTicks\":20}");
        assertEquals(Panne.BATTERIE, moteur.panneDe("TN-SOU-001"));
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-002"), "seul le Porteur visé est touché");
    }

    @Test
    void laDegradationLenteEstForceeEtReparee() {
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"DEGRADATION_BATTERIE\"}");
        assertTrue(moteur.degradationEnCours("TN-SOU-001"));
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"), "pas de panne franche : une baisse progressive");
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"AUCUNE\"}");
        assertFalse(moteur.degradationEnCours("TN-SOU-001"));
    }

    @Test
    void aucuneRepareLePorteur() {
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"RESEAU\",\"dureeTicks\":20}");
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"AUCUNE\"}");
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void laDureeEstFacultativeEtBornee() {
        assertEquals(20, new CommandePanne("X", PanneForcee.ECRAN, null).dureeEffective());
        assertEquals(1, new CommandePanne("X", PanneForcee.ECRAN, -5).dureeEffective());
        assertEquals(720, new CommandePanne("X", PanneForcee.ECRAN, 100000).dureeEffective());

        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"ECRAN\"}");
        assertEquals(Panne.ECRAN, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void echecDeLaProchaineCommande() {
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"ECHEC_COMMANDE\"}");
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"), "ce n'est pas une panne");
        var echec = moteur.executerCommande("TN-SOU-001", "MODE_ECONOMIE", java.util.Map.of("actif", true));
        assertFalse(echec.reussie());
        assertEquals("Échec forcé (démonstration)", echec.message());
        assertTrue(moteur.executerCommande("TN-SOU-001", "MODE_ECONOMIE", java.util.Map.of("actif", false)).reussie(),
                "une seule commande échoue");
    }

    @Test
    void deuxPannesSimultaneesSeCumulentSansSAnnuler() {
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"ECRAN\",\"dureeTicks\":20,\"severite\":\"MOYENNE\"}");
        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"RESEAU\",\"dureeTicks\":20,\"severite\":\"LEGERE\"}");
        assertEquals(java.util.Set.of("ECRAN", "RESEAU"), moteur.pannesSimuleesDe("TN-SOU-001"));
        assertEquals(java.util.Set.of(), moteur.pannesSimuleesDe("TN-SOU-002"), "l'autre Porteur n'est pas touché");

        recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"AUCUNE\"}");
        assertEquals(java.util.Set.of(), moteur.pannesSimuleesDe("TN-SOU-001"), "AUCUNE restaure toutes les pannes");
        assertNull(moteur.pannesSimuleesDe("TN-INCONNU"));
    }

    @Test
    void lesCommandesInvalidesSontIgnoreesSansException() {
        assertDoesNotThrow(() -> {
            recevoir("pas du json");
            recevoir("{\"porteurCode\":\"TN-SOU-001\",\"panne\":\"EXPLOSION\"}");
            recevoir("{\"panne\":\"BATTERIE\"}");
            recevoir("{\"porteurCode\":\"TN-INCONNU\",\"panne\":\"BATTERIE\"}");
        });
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"));
        assertNull(moteur.panneDe("TN-INCONNU"));
    }
}
