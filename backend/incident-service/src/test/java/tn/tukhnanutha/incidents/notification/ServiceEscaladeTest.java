package tn.tukhnanutha.incidents.notification;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.depot.NotificationCourrielRepository;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.domaine.NotificationCourriel;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.StatutNotification;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.kafka.AlerteRecue;
import tn.tukhnanutha.incidents.service.ConfigTestIncidents;
import tn.tukhnanutha.incidents.service.HorlogeReglable;
import tn.tukhnanutha.incidents.service.IncidentService;
import tn.tukhnanutha.incidents.service.ServiceSla;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** Paliers d'escalade, e-mails (annuaire et SMTP simulés), reprises, idempotence et nouveau cycle après réouverture. */
@SpringBootTest
@Import(ConfigTestIncidents.class)
class ServiceEscaladeTest {

    private static final AtomicLong SEQUENCE = new AtomicLong(20000);

    @Autowired ServiceEscalade escalade;
    @Autowired IncidentService service;
    @Autowired IncidentRepository incidents;
    @Autowired NotificationCourrielRepository notifications;
    @Autowired HorlogeReglable horloge;
    @Autowired ConfigTestIncidents.PublicateurMemoire publicateur;
    @Autowired ConfigTestIncidents.AnnuaireFaux annuaire;
    @Autowired ConfigTestIncidents.CourrielFaux smtp;
    @Autowired ServiceSla sla;

    private Long id;

    @BeforeEach
    void preparer() {
        nettoyer();
        sla.initialiser();
        sla.modifier(tn.tukhnanutha.incidents.domaine.Priorite.CRITIQUE, new tn.tukhnanutha.incidents.domaine.DelaisSla(15, 240));
        horloge.regler(ConfigTestIncidents.DEPART);
        service.traiterAlerte(alerte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE, "Batterie à 8 %"));
        id = publicateur.dernier().id();
        publicateur.publies.clear();
    }

    @AfterEach
    void nettoyer() {
        notifications.deleteAll();
        incidents.deleteAll();
        publicateur.publies.clear();
        smtp.vider();
        annuaire.reinitialiser();
    }

    private AlerteRecue alerte(String porteur, String metrique, Severite severite, String message) {
        return new AlerteRecue(SEQUENCE.incrementAndGet(), porteur, "Règle " + metrique, metrique, severite,
                StatutAlerte.OUVERTE, message, horloge.instant(), null, TypeAlerte.REGLE);
    }

    private void apres(Duration duree) {
        horloge.regler(ConfigTestIncidents.DEPART.plus(duree));
    }

    private List<NotificationCourriel> lignes() {
        return notifications.findByIncidentIdOrderByIdAsc(id);
    }

    // ---------------------------------------------------------------- paliers

    @Test
    void rienNeSePasseAvantLesDeuxTiersDuDelai() {
        apres(Duration.ofMinutes(9));
        escalade.executer();
        assertThat(smtp.envoyes).isEmpty();
        assertThat(lignes()).isEmpty();
    }

    @Test
    void leRappelPartAuxOperateursAvecAdresseUneSeuleFois() {
        apres(Duration.ofMinutes(10));
        escalade.executer();

        assertThat(smtp.adresses()).containsExactlyInAnyOrder("operateur@demo.tukhnanutha.tn", "operateur2@demo.tukhnanutha.tn");
        var courriel = smtp.envoyes.get(0);
        assertThat(courriel.sujet()).isEqualTo(String.format(
                "[Supervision] Rappel — incident INC-%04d (Critique) à acquitter sur TN-SOU-001", id));
        assertThat(courriel.corps()).contains("Vous recevez ce rappel", "Batterie à 8 %", "/incidents/" + id);
        assertThat(lignes()).singleElement().satisfies(n -> {
            assertThat(n.getNiveau()).isEqualTo(NiveauEscalade.RAPPEL);
            assertThat(n.getStatut()).isEqualTo(StatutNotification.ENVOYEE);
            assertThat(n.getEnvoyeLe()).isEqualTo(horloge.instant());
        });
        // l'incident publié porte la ligne de chronologie, sans compter l'escalade 1
        assertThat(publicateur.dernier().evenements()).anyMatch(e -> e.type().name().equals("ESCALADE"));
        assertThat(publicateur.dernier().escaladeMax()).isNull();

        escalade.executer();
        apres(Duration.ofMinutes(12));
        escalade.executer();
        assertThat(smtp.envoyes).hasSize(2); // aucun doublon
    }

    @Test
    void lEscalade1VaAuResponsableTpotSeulementSiLIncidentNEstPasAcquitte() {
        apres(Duration.ofMinutes(16));
        escalade.executer();
        // le rappel non parti est rattrapé dans le même passage, avant l'escalade 1
        assertThat(smtp.adresses()).containsExactly("operateur@demo.tukhnanutha.tn", "operateur2@demo.tukhnanutha.tn",
                "resp.tpot@demo.tukhnanutha.tn");
        assertThat(lignes()).extracting(NotificationCourriel::getNiveau)
                .containsExactly(NiveauEscalade.RAPPEL, NiveauEscalade.ESCALADE_1);
        assertThat(smtp.envoyes.get(0).sujet()).contains("Rappel", "à acquitter");
        assertThat(smtp.envoyes.get(2).sujet()).contains("Escalade niveau 1", "non acquitté");
        assertThat(smtp.envoyes.get(2).corps()).contains("dépassée de");
        assertThat(publicateur.dernier().escaladeMax()).isEqualTo(NiveauEscalade.ESCALADE_1);
    }

    @Test
    void unIncidentAcquitteDansLesDelaisNeDeclencheNiRappelNiEscalade1() {
        apres(Duration.ofMinutes(5));
        service.acquitter(id, "operateur");
        apres(Duration.ofMinutes(40));
        escalade.executer();
        assertThat(smtp.envoyes).isEmpty();
        assertThat(lignes()).isEmpty();
    }

    @Test
    void lEscalade2VaALaDirectionMemeAcquitte() {
        apres(Duration.ofMinutes(5));
        service.acquitter(id, "operateur");
        apres(Duration.ofHours(4).plusSeconds(30));
        escalade.executer();
        assertThat(smtp.adresses()).containsExactly("direction@demo.tukhnanutha.tn");
        assertThat(smtp.envoyes.get(0).sujet()).contains("Escalade niveau 2", "non résolu");
        assertThat(publicateur.dernier().escaladeMax()).isEqualTo(NiveauEscalade.ESCALADE_2);
    }

    @Test
    void unIncidentOuvertTresEnRetardEmetLesDeuxEscalades() {
        apres(Duration.ofHours(5));
        escalade.executer();
        assertThat(smtp.adresses()).containsExactlyInAnyOrder("operateur@demo.tukhnanutha.tn",
                "operateur2@demo.tukhnanutha.tn", "resp.tpot@demo.tukhnanutha.tn", "direction@demo.tukhnanutha.tn");
        assertThat(lignes()).extracting(NotificationCourriel::getNiveau)
                .containsExactly(NiveauEscalade.RAPPEL, NiveauEscalade.ESCALADE_1, NiveauEscalade.ESCALADE_2);
    }

    @Test
    void unIncidentResoluNEscaladePlus() {
        apres(Duration.ofMinutes(5));
        service.acquitter(id, "operateur");
        service.resoudre(id, "operateur", "Batterie remplacée sur site");
        apres(Duration.ofHours(6));
        escalade.executer();
        assertThat(smtp.envoyes).isEmpty();
    }

    @Test
    void uneReouvertureOuvreUnNouveauCycleDePaliers() {
        apres(Duration.ofMinutes(10));
        escalade.executer(); // rappel du cycle 0
        service.acquitter(id, "operateur");
        service.resoudre(id, "operateur", "Batterie remplacée sur site");
        smtp.vider();

        apres(Duration.ofHours(1));
        service.traiterAlerte(alerte("TN-SOU-001", "BATTERIE_PCT", Severite.CRITIQUE, "Batterie à 6 %"));
        assertThat(publicateur.dernier().reouvertures()).isEqualTo(1);
        apres(Duration.ofHours(1).plusMinutes(10));
        escalade.executer();

        assertThat(smtp.adresses()).containsExactlyInAnyOrder("operateur@demo.tukhnanutha.tn", "operateur2@demo.tukhnanutha.tn");
        assertThat(lignes()).extracting(NotificationCourriel::getCycleOuverture).containsExactly(0, 1);
    }

    // ---------------------------------------------------------------- pannes

    @Test
    void unEchecPartielEstRepris_sansDoublonPourLesDestinatairesDejaServis() {
        smtp.adressesRefusees.add("operateur2@demo.tukhnanutha.tn");
        apres(Duration.ofMinutes(10));
        escalade.executer();
        assertThat(smtp.adresses()).containsExactly("operateur@demo.tukhnanutha.tn");
        assertThat(lignes()).singleElement().satisfies(n -> {
            assertThat(n.getStatut()).isEqualTo(StatutNotification.A_ENVOYER);
            assertThat(n.getTentatives()).isEqualTo(1);
            assertThat(n.getDerniereErreur()).contains("operateur2").doesNotContain("@");
        });

        smtp.adressesRefusees.clear();
        escalade.executer();
        assertThat(smtp.adresses()).containsExactly("operateur@demo.tukhnanutha.tn", "operateur2@demo.tukhnanutha.tn");
        assertThat(lignes().get(0).getStatut()).isEqualTo(StatutNotification.ENVOYEE);
    }

    @Test
    void apresTroisEssaisLePalierPasseEnEchecMaisLEscaladeEstDansLIncident() {
        smtp.adressesRefusees.add("operateur@demo.tukhnanutha.tn");
        smtp.adressesRefusees.add("operateur2@demo.tukhnanutha.tn");
        apres(Duration.ofMinutes(10));
        for (int i = 0; i < 5; i++) {
            escalade.executer();
        }
        assertThat(smtp.envoyes).isEmpty();
        assertThat(lignes()).singleElement().satisfies(n -> {
            assertThat(n.getStatut()).isEqualTo(StatutNotification.ECHEC);
            assertThat(n.getTentatives()).isEqualTo(3);
        });
        assertThat(publicateur.dernier().evenements()).anyMatch(e -> e.type().name().equals("ESCALADE"));
    }

    @Test
    void unAnnuaireIndisponibleRetardeLesEmailsSansBloquerLEscalade() {
        annuaire.panne = new IllegalStateException("user-service injoignable");
        apres(Duration.ofMinutes(16));
        escalade.executer();
        assertThat(smtp.envoyes).isEmpty();
        assertThat(lignes()).hasSize(2).allSatisfy(n -> {
            assertThat(n.getStatut()).isEqualTo(StatutNotification.A_ENVOYER);
            assertThat(n.getDerniereErreur()).contains("Annuaire");
        });
        assertThat(publicateur.dernier().escaladeMax()).isEqualTo(NiveauEscalade.ESCALADE_1);

        annuaire.panne = null;
        escalade.executer();
        assertThat(smtp.adresses()).contains("resp.tpot@demo.tukhnanutha.tn");
        assertThat(lignes()).extracting(NotificationCourriel::getStatut).containsOnly(StatutNotification.ENVOYEE);
    }

    @Test
    void sansAucuneAdresseLePalierEstMarqueSansDestinataire() {
        annuaire.comptes.removeIf(c -> c.role().equals("DIRECTION"));
        apres(Duration.ofHours(5));
        escalade.executer();
        assertThat(smtp.adresses()).contains("resp.tpot@demo.tukhnanutha.tn").doesNotContain("direction@demo.tukhnanutha.tn");
        assertThat(lignes()).extracting(NotificationCourriel::getStatut)
                .containsExactly(StatutNotification.ENVOYEE, StatutNotification.ENVOYEE, StatutNotification.SANS_DESTINATAIRE);
    }

    @Test
    void unCompteSansAdresseEstIgnoreSansEmpecherLesAutres() {
        apres(Duration.ofMinutes(10));
        escalade.executer();
        assertThat(smtp.adresses()).doesNotContain((String) null);
        assertThat(smtp.envoyes).hasSize(2); // « sans.adresse » ignoré
        IncidentDto dernier = publicateur.dernier();
        assertThat(dernier.numero()).isNotBlank();
    }
}
