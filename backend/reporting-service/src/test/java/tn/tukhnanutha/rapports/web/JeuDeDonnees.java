package tn.tukhnanutha.rapports.web;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import tn.tukhnanutha.rapports.service.IngestionService;
import tn.tukhnanutha.rapports.stockage.AgregatHoraireRepository;
import tn.tukhnanutha.rapports.stockage.AlerteRapportRepository;
import tn.tukhnanutha.rapports.stockage.AudienceHeureRepository;
import tn.tukhnanutha.rapports.stockage.CommandeRapportRepository;
import tn.tukhnanutha.rapports.stockage.InterventionRapportRepository;
import tn.tukhnanutha.rapports.stockage.PorteurRapportRepository;
import tn.tukhnanutha.rapports.stockage.TransitionParcRepository;
import tn.tukhnanutha.rapports.stockage.TransitionStatutRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/**
 * Jeu de données commun aux tests d'API, injecté comme le feraient les topics Kafka (JSON brut).
 * Horloge : 30/10/2026 12h00 UTC (13h00 à Tunis) ; « aujourd'hui » commence le 29/10 à 23h00 UTC.
 * <ul>
 *   <li>TN-SOU-001 (type A, Sousse, appris par le topic parc) et TN-TUN-002 (type D, Tunis, appris par les mesures) :
 *       une mesure par minute de 10h00 à 11h59.</li>
 *   <li>TN-SOU-001 DÉGRADÉ de 10h30 à 11h00 ; TN-TUN-002 sans changement.</li>
 *   <li>Alertes : écran (MAJEURE, acquittée en 10 min, résolue en 30 min) sur SOU-001, batterie (CRITIQUE) sur TUN-002 ;
 *       une alerte hors ligne de l'avant-veille, hors période.</li>
 *   <li>Commandes : REDEMARRER_COEUR exécutée et échouée, MODE_ECONOMIE expirée et en cours.</li>
 *   <li>Interventions : écran terminée en 1 h 30 par « technicien », batterie planifiée sans technicien.</li>
 * </ul>
 */
@TestConfiguration
class JeuDeDonnees {

    static final Instant MAINTENANT = Instant.parse("2026-10-30T12:00:00Z");

    @Bean
    @Primary
    HorlogeReglable horlogeTest() {
        return new HorlogeReglable(MAINTENANT);
    }

    static JwtRequestPostProcessor jeton(String login, String role) {
        return jeton(login, role, null);
    }

    static JwtRequestPostProcessor jeton(String login, String role, String filiale) {
        return jwt().jwt(j -> {
                    j.subject(login).claim("preferred_username", login);
                    if (filiale != null) {
                        j.claim("filiale", filiale);
                    }
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    static void vider(PorteurRapportRepository porteurs, TransitionParcRepository parc, TransitionStatutRepository statuts,
                      AgregatHoraireRepository agregats, AudienceHeureRepository audiences, AlerteRapportRepository alertes,
                      CommandeRapportRepository commandes, InterventionRapportRepository interventions) {
        porteurs.deleteAll();
        parc.deleteAll();
        statuts.deleteAll();
        agregats.deleteAll();
        audiences.deleteAll();
        alertes.deleteAll();
        commandes.deleteAll();
        interventions.deleteAll();
    }

    static void charger(IngestionService ingestion) {
        ingestion.traiterParc("""
                {"type":"AJOUT","porteurCode":"TN-SOU-001","horodatage":"2026-10-01T08:00:00Z","source":"parc-service",
                 "porteur":{"code":"TN-SOU-001","type":"A","ville":"Sousse","latitude":35.8,"longitude":10.6,"statut":"EN_SERVICE"}}""");

        List<String> mesures = new ArrayList<>();
        for (int minute = 0; minute < 120; minute++) {
            Instant t = Instant.parse("2026-10-30T10:00:00Z").plusSeconds(60L * minute);
            String heureSimulee = String.format("%02d:00", (minute / 5) % 24);
            // SOU-001 : 3600 W solaires, 1800 W consommés, 10 utilisateurs, écran éteint 1 minute sur 4
            mesures.add(mesure("TN-SOU-001", "A", null, t, 3600, 0, 1800, 10, minute % 4 != 0, heureSimulee));
            mesures.add(mesure("TN-TUN-002", "D", "Tunis", t, 0, 1200, 600, 4, false, heureSimulee));
        }
        ingestion.traiterMesures(mesures.subList(0, 120));
        ingestion.traiterMesures(mesures.subList(120, 240));

        ingestion.traiterStatut(statut("TN-SOU-001", "EN_SERVICE", "DEGRADE", "2026-10-30T10:30:00Z"));
        ingestion.traiterStatut(statut("TN-SOU-001", "DEGRADE", "EN_SERVICE", "2026-10-30T11:00:00Z"));

        ingestion.traiterAlerte(alerte("NOUVELLE", 1, "TN-SOU-001", "ECRAN_ACTIF", "MAJEURE", "OUVERTE", "2026-10-30T10:00:00Z", null, null));
        ingestion.traiterAlerte(alerte("MISE_A_JOUR", 1, "TN-SOU-001", "ECRAN_ACTIF", "MAJEURE", "RESOLUE", "2026-10-30T10:00:00Z", "2026-10-30T10:10:00Z", "2026-10-30T10:30:00Z"));
        // message en retard : ne fait pas reculer l'alerte
        ingestion.traiterAlerte(alerte("MISE_A_JOUR", 1, "TN-SOU-001", "ECRAN_ACTIF", "MAJEURE", "ACQUITTEE", "2026-10-30T10:00:00Z", "2026-10-30T10:10:00Z", null));
        ingestion.traiterAlerte(alerte("NOUVELLE", 2, "TN-TUN-002", "BATTERIE_PCT", "CRITIQUE", "OUVERTE", "2026-10-30T11:00:00Z", null, null));
        ingestion.traiterAlerte(alerte("NOUVELLE", 3, "TN-TUN-002", "HORS_LIGNE", "CRITIQUE", "OUVERTE", "2026-10-28T11:00:00Z", null, null));

        ingestion.traiterCommande(commande(1, "TN-SOU-001", "REDEMARRER_COEUR", "EXECUTEE"));
        ingestion.traiterCommande(commande(2, "TN-SOU-001", "REDEMARRER_COEUR", "ECHOUEE"));
        ingestion.traiterCommande(commande(3, "TN-TUN-002", "MODE_ECONOMIE", "EXPIREE"));
        ingestion.traiterCommande(commande(4, "TN-TUN-002", "MODE_ECONOMIE", "ENVOYEE"));

        ingestion.traiterIntervention("""
                {"id":1,"porteurCode":"TN-SOU-001","alerteId":1,"alerteMetrique":"ECRAN_ACTIF","technicien":"technicien",
                 "technicienNom":"Tarek Technicien","statut":"TERMINEE","creeLe":"2026-10-30T10:00:00Z","dateFin":"2026-10-30T11:30:00Z"}""");
        ingestion.traiterIntervention("""
                {"id":2,"porteurCode":"TN-TUN-002","alerteId":2,"alerteMetrique":"BATTERIE_PCT","technicien":null,
                 "statut":"PLANIFIEE","creeLe":"2026-10-30T11:05:00Z","dateFin":null}""");
    }

    static String mesure(String code, String type, String ville, Instant t, double solaire, double eolien, double conso,
                         int utilisateurs, boolean ecran, String heureSimulee) {
        return """
                {"porteurCode":"%s","type":"%s","ville":%s,"horodatage":"%s","recueA":"%s","heureSimulee":"%s",
                 "batteriePct":80,"productionSolaireW":%s,"productionEolienneW":%s,"consommationW":%s,
                 "utilisateursWifi":%d,"debitMbps":50,"ecranActif":%s,"temperatureC":24}"""
                .formatted(code, type, ville == null ? "null" : "\"" + ville + "\"", t, t, heureSimulee,
                        solaire, eolien, conso, utilisateurs, ecran);
    }

    static String statut(String code, String ancien, String nouveau, String t) {
        return """
                {"porteurCode":"%s","ancienStatut":"%s","nouveauStatut":"%s","raisons":[],"horodatage":"%s"}"""
                .formatted(code, ancien, nouveau, t);
    }

    static String alerte(String type, long id, String code, String metrique, String severite, String statut,
                         String ouverte, String acquittee, String resolue) {
        return """
                {"type":"%s","alerte":{"id":%d,"porteurCode":"%s","regleNom":"r","metrique":"%s","severite":"%s",
                 "statut":"%s","message":"m","ouverteAt":"%s","acquitteeAt":%s,"resolueAt":%s}}"""
                .formatted(type, id, code, metrique, severite, statut, ouverte,
                        acquittee == null ? "null" : "\"" + acquittee + "\"", resolue == null ? "null" : "\"" + resolue + "\"");
    }

    static String commande(long id, String code, String type, String statut) {
        return """
                {"id":%d,"porteurCode":"%s","type":"%s","parametres":{},"statut":"%s","auteur":"operateur",
                 "creeLe":"2026-10-30T10:%02d:00Z","dateFin":null}""".formatted(id, code, type, statut, id);
    }
}
