package tn.tukhnanutha.simulateur.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tn.tukhnanutha.simulateur.MoteurSimulation;
import tn.tukhnanutha.simulateur.config.MqttProperties;
import tn.tukhnanutha.simulateur.config.SimulateurProperties;
import tn.tukhnanutha.simulateur.modele.FichePorteur;
import tn.tukhnanutha.simulateur.modele.Panne;
import tn.tukhnanutha.simulateur.modele.TypePorteur;
import tn.tukhnanutha.simulateur.mqtt.PublicateurMqtt;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Quelles interventions terminées réparent le Porteur simulé : correctives (tout), énergie (batterie seulement). */
class AbonneInterventionsTest {

    private MoteurSimulation moteur() {
        var mqtt = new MqttProperties("tcp://nulle-part:1883", "test", "t/{code}", "simulateur/pannes",
                "porteurs/+/commandes", "porteurs/{code}/commandes/ack", 1);
        var moteur = new MoteurSimulation(new SimulateurProperties(24, 5000, 288, 8, 0, true, 2026, 0, 3000),
                new PublicateurMqtt(mqtt, new ObjectMapper()));
        moteur.appliquerRegistre(List.of(new FichePorteur("TN-SOU-001", TypePorteur.B, "Sousse", 35.8, 10.6, "EN_SERVICE")));
        return moteur;
    }

    private void recevoir(MoteurSimulation moteur, String json) {
        // comme l'ObjectMapper de Spring Boot : les champs inconnus du message complet sont ignorés
        var mapper = new ObjectMapper().configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        new AbonneInterventions(moteur, mapper).recevoir(json);
    }

    private static String message(String nature, String domaines, String pieces) {
        return "{\"id\":7,\"porteurCode\":\"TN-SOU-001\",\"statut\":\"TERMINEE\",\"nature\":\"" + nature + "\","
                + "\"domainesControle\":" + domaines + ",\"piecesRemplacees\":" + pieces + ",\"champInconnu\":1}";
    }

    @Test
    void uneInterventionPreventiveEnergieTerminéeRepareLaPanneBatterie() {
        var moteur = moteur();
        moteur.forcerPanne("TN-SOU-001", Panne.BATTERIE, 20);
        recevoir(moteur, message("PREVENTIVE", "[\"ENERGIE\"]", "{}"));
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void uneInterventionPreventiveAvecBatterieRemplaceeRepareAussi() {
        var moteur = moteur();
        moteur.forcerPanne("TN-SOU-001", Panne.BATTERIE, 20);
        recevoir(moteur, message("PREVENTIVE", "[\"RESEAU\"]", "{\"ENERGIE\":{\"reference\":\"B\",\"numeroSerie\":\"S\"}}"));
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void uneInterventionPreventiveReseauNeRepareRien() {
        var moteur = moteur();
        moteur.forcerPanne("TN-SOU-001", Panne.BATTERIE, 20);
        recevoir(moteur, message("PREVENTIVE", "[\"RESEAU\"]", "{}"));
        assertEquals(Panne.BATTERIE, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void uneInterventionEnergieNeRepareQueLaBatterie() {
        var moteur = moteur();
        moteur.forcerPanne("TN-SOU-001", Panne.ECRAN, 20);
        recevoir(moteur, message("PREVENTIVE", "[\"ENERGIE\"]", "{}"));
        assertEquals(Panne.ECRAN, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void uneInterventionNonTermineeNeRepareRien() {
        var moteur = moteur();
        moteur.forcerPanne("TN-SOU-001", Panne.BATTERIE, 20);
        recevoir(moteur, message("PREVENTIVE", "[\"ENERGIE\"]", "{}").replace("TERMINEE", "EN_COURS"));
        assertEquals(Panne.BATTERIE, moteur.panneDe("TN-SOU-001"));
    }

    @Test
    void lAncienComportementCorrectifEstConserve() {
        var moteur = moteur();
        moteur.forcerPanne("TN-SOU-001", Panne.ECRAN, 20);
        recevoir(moteur, "{\"id\":8,\"porteurCode\":\"TN-SOU-001\",\"statut\":\"TERMINEE\"}");
        assertEquals(Panne.AUCUNE, moteur.panneDe("TN-SOU-001"));
        assertTrue(new InterventionRecue(1L, "X", "TERMINEE", null).estCorrectiveTerminee());
        assertFalse(new InterventionRecue(1L, "X", "TERMINEE", "PREVENTIVE").estCorrectiveTerminee());
    }
}
