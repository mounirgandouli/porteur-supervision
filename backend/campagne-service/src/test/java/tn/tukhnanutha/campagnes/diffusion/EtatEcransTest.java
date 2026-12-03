package tn.tukhnanutha.campagnes.diffusion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.tukhnanutha.campagnes.CampagnesProperties;
import tn.tukhnanutha.campagnes.domaine.EtatEcran;
import tn.tukhnanutha.campagnes.kafka.Messages;
import tn.tukhnanutha.campagnes.parc.RegistreParcMemoire;
import tn.tukhnanutha.campagnes.service.HorlogeReglable;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** État des écrans reconstruit depuis les messages Kafka (JSON réels des autres services) et horloge de diffusion. */
class EtatEcransTest {

    static final Instant T0 = Instant.parse("2026-11-10T08:00:00Z");

    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    HorlogeReglable horloge = new HorlogeReglable(T0);
    RegistreParcMemoire registre = new RegistreParcMemoire();
    HorlogeDiffusion diffusion;
    EtatEcrans etat;

    @BeforeEach
    void preparer() {
        diffusion = new HorlogeDiffusion(new CampagnesProperties("/tmp", "Africa/Tunis", "SIMULEE", List.of()), horloge);
        etat = new EtatEcrans(registre, diffusion);
        etat.appliquerParc(parc("PREMIERE_FICHE", "TN-TUN-001", "A", "Tunis", "EN_SERVICE"));
    }

    Messages.EvenementParc parc(String type, String code, String typePorteur, String ville, String statut) {
        return new Messages.EvenementParc(type, code, new Messages.FichePorteur(code, typePorteur, ville, statut));
    }

    Messages.MesureRecue mesure(Instant recue, String heure, boolean ecran, String contenu, int wifi) {
        return new Messages.MesureRecue("TN-TUN-001", recue, heure, wifi, ecran, contenu, null, null, null);
    }

    @Test
    void unPorteurAbsentDuTopicParcEstCompleteParSesMesures() {
        // le statut administratif vient de la mesure, jamais supposé
        etat.appliquerMesure(new Messages.MesureRecue("TN-SOU-002", T0, "10:00", 3, true, "defaut", "C", "Sousse", "EN_SERVICE"));
        etat.appliquerMesure(new Messages.MesureRecue("TN-SOU-003", T0, "10:00", 0, false, "defaut", "B", "Sousse", "EN_MAINTENANCE"));
        assertThat(registre.trouver("TN-SOU-002")).get().extracting("ville", "statutParc").containsExactly("Sousse", "EN_SERVICE");
        assertThat(registre.trouver("TN-SOU-003")).get().extracting("statutParc").isEqualTo("EN_MAINTENANCE");

        // un événement du parc fait foi ; une mesure ne modifie jamais un Porteur déjà connu
        etat.appliquerParc(parc("MAINTENANCE_DEBUT", "TN-SOU-002", "C", "Sousse", "EN_MAINTENANCE"));
        etat.appliquerMesure(new Messages.MesureRecue("TN-SOU-002", T0.plusSeconds(5), "10:05", 3, true, "defaut", "C", "Autre", "EN_SERVICE"));
        assertThat(registre.trouver("TN-SOU-002")).get().extracting("ville", "statutParc").containsExactly("Sousse", "EN_MAINTENANCE");

        // sans statut (ancien message), sans type ni ville, ou avec un type inconnu : rien n'est ajouté
        etat.appliquerMesure(new Messages.MesureRecue("TN-X-0", T0, "10:00", 0, true, "x", "C", "Sousse", null));
        etat.appliquerMesure(new Messages.MesureRecue("TN-X-1", T0, "10:00", 0, true, "x", null, null, "EN_SERVICE"));
        etat.appliquerMesure(new Messages.MesureRecue("TN-X-2", T0, "10:00", 0, true, "x", "Z", "Sousse", "EN_SERVICE"));
        assertThat(registre.trouver("TN-X-0")).isEmpty();
        assertThat(registre.trouver("TN-X-1")).isEmpty();
        assertThat(registre.trouver("TN-X-2")).isEmpty();
    }

    @Test
    void lePorteurDuRegistreEstCiblableEtSonEtatSuitLesMesures() {
        assertThat(registre.tous()).extracting("code").containsExactly("TN-TUN-001");
        assertThat(etat.etatDe("TN-TUN-001").derniereMesure()).isNull();
        assertThat(etat.etatDe("TN-INCONNU")).isNull();

        etat.appliquerMesure(mesure(T0, "10:00", true, "camp-5", 14));
        EtatEcran e = etat.etatDe("TN-TUN-001");
        assertThat(e.statutParc()).isEqualTo("EN_SERVICE");
        assertThat(e.ecranActif()).isTrue();
        assertThat(e.contenuEcran()).isEqualTo("camp-5");
        assertThat(e.utilisateursWifi()).isEqualTo(14);
        assertThat(e.derniereMesure()).isEqualTo(T0);
        assertThat(diffusion.heureA(T0.plusSeconds(5))).contains(LocalTime.of(10, 24));
    }

    @Test
    void uneMesureAnterieureNeRemplacePasLaPlusRecente() {
        etat.appliquerMesure(mesure(T0.plusSeconds(10), "10:05", true, "camp-5", 1));
        etat.appliquerMesure(mesure(T0, "10:00", false, "autre", 2));
        assertThat(etat.etatDe("TN-TUN-001").contenuEcran()).isEqualTo("camp-5");
    }

    @Test
    void horsLigneUneMesureLeRetablit() {
        etat.appliquerMesure(mesure(T0, "10:00", true, "camp-5", 1));
        etat.appliquerStatut(new Messages.ChangementStatut("TN-TUN-001", "HORS_LIGNE"));
        assertThat(etat.etatDe("TN-TUN-001").horsLigne()).isTrue();
        etat.appliquerMesure(mesure(T0.plusSeconds(60), "10:30", true, "camp-5", 1));
        assertThat(etat.etatDe("TN-TUN-001").horsLigne()).isFalse();
    }

    @Test
    void seulesLesAlertesEcranOuvertesCompten() {
        etat.appliquerAlerte(new Messages.AlerteRecue(1L, "TN-TUN-001", "BATTERIE_PCT", "OUVERTE"));
        assertThat(etat.etatDe("TN-TUN-001").alerteEcranActive()).isFalse();
        etat.appliquerAlerte(new Messages.AlerteRecue(2L, "TN-TUN-001", "ECRAN_ACTIF", "OUVERTE"));
        assertThat(etat.etatDe("TN-TUN-001").alerteEcranActive()).isTrue();
        etat.appliquerAlerte(new Messages.AlerteRecue(2L, "TN-TUN-001", "ECRAN_ACTIF", "ACQUITTEE"));
        assertThat(etat.etatDe("TN-TUN-001").alerteEcranActive()).isTrue();
        etat.appliquerAlerte(new Messages.AlerteRecue(2L, "TN-TUN-001", "ECRAN_ACTIF", "RESOLUE"));
        assertThat(etat.etatDe("TN-TUN-001").alerteEcranActive()).isFalse();
    }

    @Test
    void leRegistreSuitLesFichesEtLesSuppressions() {
        etat.appliquerParc(parc("MAINTENANCE", "TN-TUN-001", "A", "Tunis", "EN_MAINTENANCE"));
        assertThat(etat.etatDe("TN-TUN-001").statutParc()).isEqualTo("EN_MAINTENANCE");
        etat.appliquerParc(new Messages.EvenementParc("PREMIERE_CONNEXION", "TN-TUN-001", null));
        assertThat(etat.etatDe("TN-TUN-001").statutParc()).isEqualTo("EN_MAINTENANCE");
        etat.appliquerParc(parc("CREATION", "TN-X", "Z", "Tunis", "PLANIFIE"));
        assertThat(registre.trouver("TN-X")).isEmpty();
        etat.appliquerParc(new Messages.EvenementParc("SUPPRESSION", "TN-TUN-001", null));
        assertThat(registre.trouver("TN-TUN-001")).isEmpty();
    }

    @Test
    void lesMessagesReelsDesAutresServicesSontLus() throws Exception {
        String evenement = "{\"type\":\"CREATION\",\"porteurCode\":\"TN-SFX-002\",\"horodatage\":\"2026-11-10T08:00:00Z\","
                + "\"source\":\"parc-service\",\"motif\":null,\"porteur\":{\"code\":\"TN-SFX-002\",\"type\":\"B\","
                + "\"ville\":\"Sfax\",\"latitude\":34.7,\"longitude\":10.7,\"statut\":\"EN_SERVICE\","
                + "\"dateMiseEnServicePrevue\":null,\"miseEnServiceAt\":null}}";
        etat.appliquerParc(json.readValue(evenement, Messages.EvenementParc.class));
        assertThat(registre.trouver("TN-SFX-002")).get().extracting("ville").isEqualTo("Sfax");

        String mesure = "{\"porteurCode\":\"TN-SFX-002\",\"type\":\"B\",\"ville\":\"Sfax\",\"latitude\":34.7,"
                + "\"longitude\":10.7,\"horodatage\":\"2026-11-10T08:00:00Z\",\"recueA\":\"2026-11-10T08:00:01Z\","
                + "\"heureSimulee\":\"18:30\",\"batteriePct\":80.0,\"utilisateursWifi\":22,\"ecranActif\":true,"
                + "\"modeEconomie\":false,\"contenuEcran\":\"campagne-standard\",\"autreChamp\":1}";
        etat.appliquerMesure(json.readValue(mesure, Messages.MesureRecue.class));
        assertThat(etat.etatDe("TN-SFX-002").utilisateursWifi()).isEqualTo(22);
        assertThat(diffusion.heureA(Instant.parse("2026-11-10T08:00:01Z"))).contains(LocalTime.of(18, 30));

        String envelope = "{\"type\":\"NOUVELLE\",\"alerte\":{\"id\":9,\"porteurCode\":\"TN-SFX-002\","
                + "\"metrique\":\"ECRAN_ACTIF\",\"statut\":\"OUVERTE\",\"severite\":\"MAJEURE\"}}";
        String brute = "{\"id\":10,\"porteurCode\":\"TN-SFX-002\",\"metrique\":\"ECRAN_ACTIF\",\"statut\":\"OUVERTE\"}";
        var a1 = tn.tukhnanutha.campagnes.kafka.AbonnesCampagnesAcces.lireAlerte(envelope, json);
        var a2 = tn.tukhnanutha.campagnes.kafka.AbonnesCampagnesAcces.lireAlerte(brute, json);
        assertThat(a1.id()).isEqualTo(9L);
        assertThat(a2.id()).isEqualTo(10L);
        etat.appliquerAlerte(a1);
        assertThat(etat.etatDe("TN-SFX-002").alerteEcranActive()).isTrue();
    }

    @Test
    void modeReelUtiliseLHeureLocale() {
        HorlogeDiffusion reelle = new HorlogeDiffusion(
                new CampagnesProperties("/tmp", "Africa/Tunis", "REELLE", List.of()), horloge);
        assertThat(reelle.simulee()).isFalse();
        // 08:00 UTC = 09:00 à Tunis (UTC+1)
        assertThat(reelle.heureA(T0)).contains(LocalTime.of(9, 0));
        assertThat(reelle.secondesEcoulees(T0, T0.plusSeconds(5))).isEqualTo(5.0);
        reelle.observerMesure("12:00", T0);
        assertThat(reelle.heureA(T0)).contains(LocalTime.of(9, 0));
    }

    @Test
    void sansMesureRecenteLHeureSimuleeEstInconnue() {
        assertThat(diffusion.heureA(T0)).isEmpty();
        etat.appliquerMesure(mesure(T0, "10:00", true, "x", 0));
        assertThat(diffusion.heureA(T0.plusSeconds(61))).isEmpty();
    }
}
