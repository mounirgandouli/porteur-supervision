package tn.tukhnanutha.alertes.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.Alerte;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.kafka.AbonneInterventions;
import tn.tukhnanutha.alertes.kafka.AbonneParc;
import tn.tukhnanutha.alertes.kafka.AbonneSupervision;
import tn.tukhnanutha.alertes.service.AlerteService;
import tn.tukhnanutha.alertes.service.InitialisationRegles;
import tn.tukhnanutha.alertes.service.RegistreParc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Bout en bout côté alert-service, à partir des messages JSON exacts des topics « parc » et « statuts »
 * (copiés du broker) : un Porteur en maintenance qui passe HORS_LIGNE ne doit pas lever d'alerte.
 * Les abonnés Kafka sont désactivés dans les tests : on les instancie à la main.
 */
@SpringBootTest
@Import(ConfigTestAlertes.class)
class AbonnesKafkaTest {

    /** Événement publié par parc-service quand on met TN-TUN-001 en maintenance dans l'interface. */
    private static final String MAINTENANCE_DEBUT = """
            {"type":"MAINTENANCE_DEBUT","porteurCode":"TN-TUN-001","horodatage":"2026-10-29T11:00:00.921489077Z",
             "source":"parc-service","motif":"Remplacement de la batterie",
             "porteur":{"code":"TN-TUN-001","type":"D","ville":"Tunis","latitude":36.79441367283416,
                        "longitude":10.168658006304732,"statut":"EN_MAINTENANCE","dateMiseEnServicePrevue":"2026-10-29",
                        "miseEnServiceAt":"2026-10-29T09:06:42.219127Z"}}""";

    private static final String MAINTENANCE_FIN = MAINTENANCE_DEBUT
            .replace("MAINTENANCE_DEBUT", "MAINTENANCE_FIN")
            .replace("\"statut\":\"EN_MAINTENANCE\"", "\"statut\":\"EN_SERVICE\"");

    @Autowired AlerteService service;
    @Autowired AlerteRepository alertes;
    @Autowired RegleAlerteRepository regles;
    @Autowired InitialisationRegles initialisation;
    @Autowired RegistreParc registre;
    @Autowired HorlogeReglable horloge;
    @Autowired ObjectMapper objectMapper;

    private AbonneParc parc;
    private AbonneSupervision supervision;

    @BeforeEach
    void preparer() {
        alertes.deleteAll();
        regles.deleteAll();
        initialisation.installerSiVide();
        registre.vider();
        horloge.regler(ConfigTestAlertes.DEPART);
        parc = new AbonneParc(service, objectMapper);
        supervision = new AbonneSupervision(service, objectMapper);
    }

    private static String statut(String code, String ancien, String nouveau) {
        return """
                {"porteurCode":"%s","ancienStatut":"%s","nouveauStatut":"%s",
                 "raisons":["Aucun signal depuis plus de 30 s"],"horodatage":"2026-10-29T12:00:30.215372759Z"}"""
                .formatted(code, ancien, nouveau);
    }

    private List<Alerte> actives(String code) {
        return alertes.findByPorteurCodeAndStatutIn(code, StatutAlerte.ACTIFS);
    }

    @Test
    void unPorteurEnMaintenanceQuiPasseHorsLigneNeLevePasDAlerte() {
        parc.recevoir(MAINTENANCE_DEBUT);
        supervision.recevoirStatut(statut("TN-TUN-001", "EN_SERVICE", "HORS_LIGNE"));

        assertEquals(List.of(), actives("TN-TUN-001"));

        // contrôle : un autre Porteur, lui, lève bien l'alerte au même moment
        supervision.recevoirStatut(statut("TN-TUN-002", "EN_SERVICE", "HORS_LIGNE"));
        assertEquals(1, actives("TN-TUN-002").size());
        assertEquals("Porteur hors ligne", actives("TN-TUN-002").get(0).getRegleNom());
    }

    @Test
    void aLaFinDeLaMaintenanceLeHorsLigneEstDeNouveauSurveille() {
        parc.recevoir(MAINTENANCE_DEBUT);
        supervision.recevoirStatut(statut("TN-TUN-001", "EN_SERVICE", "HORS_LIGNE"));
        parc.recevoir(MAINTENANCE_FIN);
        supervision.recevoirStatut(statut("TN-TUN-001", "HORS_LIGNE", "HORS_LIGNE"));

        assertEquals(1, actives("TN-TUN-001").size());
    }

    @Test
    void laMiseEnMaintenanceResoutUneAlerteHorsLigneDejaOuverte() {
        supervision.recevoirStatut(statut("TN-TUN-001", "EN_SERVICE", "HORS_LIGNE"));
        assertEquals(1, actives("TN-TUN-001").size());

        parc.recevoir(MAINTENANCE_DEBUT.replace("2026-10-29T11:00:00", "2026-10-29T12:10:00"));

        assertEquals(List.of(), actives("TN-TUN-001"));
        Alerte resolue = alertes.findAll().get(0);
        assertEquals(StatutAlerte.RESOLUE, resolue.getStatut());
        assertEquals("Porteur passé en maintenance", resolue.getCommentaireResolution());
    }

    private static String mesure(String code, double batterie) {
        return """
                {"porteurCode":"%s","type":"B","horodatage":"2026-10-29T12:00:00Z","recueA":"2026-10-29T12:00:00Z",
                 "batteriePct":%s,"productionW":150,"consommationW":120,"debitMbps":60,"ecranActif":true,"temperatureC":24}"""
                .formatted(code, batterie);
    }

    private static String intervention(long id, String code, Long alerteId, String statut) {
        return """
                {"id":%d,"porteurCode":"%s","alerteId":%s,"statut":"%s","titre":"Batterie","priorite":"URGENTE"}"""
                .formatted(id, code, alerteId, statut);
    }

    @Test
    void uneInterventionTermineeResoutSonAlerteQuandLeProblemeADisparu() {
        AbonneInterventions interventions = new AbonneInterventions(service, objectMapper);
        supervision.recevoirMesure(mesure("TN-BAT-001", 15));
        Alerte faible = actives("TN-BAT-001").stream().filter(a -> a.getRegleNom().equals("Batterie faible")).findFirst().orElseThrow();

        interventions.recevoir(intervention(12, "TN-BAT-001", faible.getId(), "EN_COURS"));
        interventions.recevoir(intervention(13, "TN-AUTRE", faible.getId(), "TERMINEE"));
        assertEquals(null, alertes.findById(faible.getId()).orElseThrow().getInterventionId(),
                "intervention en cours ou sur un autre Porteur : ignorée");

        interventions.recevoir(intervention(12, "TN-BAT-001", faible.getId(), "TERMINEE"));
        Alerte notee = alertes.findById(faible.getId()).orElseThrow();
        assertEquals(12L, notee.getInterventionId());
        assertEquals(StatutAlerte.OUVERTE, notee.getStatut(), "pas de résolution d'office : on attend la mesure suivante");

        // le problème persiste : l'alerte reste ouverte
        supervision.recevoirMesure(mesure("TN-BAT-001", 16));
        assertEquals(StatutAlerte.OUVERTE, alertes.findById(faible.getId()).orElseThrow().getStatut());

        // batterie remplacée : retour dans les seuils, résolue en citant l'intervention
        supervision.recevoirMesure(mesure("TN-BAT-001", 80));
        Alerte resolue = alertes.findById(faible.getId()).orElseThrow();
        assertEquals(StatutAlerte.RESOLUE, resolue.getStatut());
        assertEquals("Retour dans les seuils (80 %) après l'intervention #12", resolue.getCommentaireResolution());
    }
}
