package tn.tukhnanutha.telemetrie.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.MesureRepository;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;
import tn.tukhnanutha.telemetrie.dto.TelemetrieMessage;
import tn.tukhnanutha.telemetrie.parc.EvenementParc;
import tn.tukhnanutha.telemetrie.parc.FichePorteur;
import tn.tukhnanutha.telemetrie.parc.TypeEvenementParc;
import tn.tukhnanutha.telemetrie.service.RegistreParcService;
import tn.tukhnanutha.telemetrie.service.ReessaiOptimiste;
import tn.tukhnanutha.telemetrie.service.TelemetrieService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pannes simulées : visibles pour les rôles à périmètre complet seulement, mises à jour sans perte (@Version). */
@SpringBootTest
@AutoConfigureMockMvc
class PannesSimuleesTest {

    private static final String CODE = "TN-PAN-001";

    @Autowired MockMvc mvc;
    @Autowired TelemetrieService service;
    @Autowired RegistreParcService registre;
    @Autowired PorteurRepository porteurs;
    @Autowired MesureRepository mesures;
    @Autowired AlerteActiveRepository alertes;
    @Autowired ObjectMapper mapper;

    private static JwtRequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static JwtRequestPostProcessor responsable(String filiale) {
        return jwt().jwt(j -> j.claim("filiale", filiale))
                .authorities(new SimpleGrantedAuthority("ROLE_RESPONSABLE_FILIALE"));
    }

    private TelemetrieMessage mesure(double batterie, Set<String> pannes) {
        return new TelemetrieMessage(CODE, "B", "Sousse", 35.8, 10.6, Instant.now(), "12:00", batterie, 300, 40, 150,
                25, 70, true, 24, 55, 18, false, null, pannes);
    }

    @BeforeEach
    void preparer() {
        mesures.deleteAll();
        alertes.deleteAll();
        porteurs.deleteAll();
        var fiche = new FichePorteur(CODE, TypePorteur.B, "Sousse", 35.8, 10.6, StatutParc.EN_SERVICE, LocalDate.now(), null);
        registre.appliquer(new EvenementParc(TypeEvenementParc.AJOUT, CODE, Instant.now(), "parc-service", null, fiche));
        service.enregistrer(mesure(80, Set.of("BATTERIE", "RESEAU")));
    }

    @Test
    void lesRolesAPerimetreCompletVoientLesPannesSimulees() throws Exception {
        for (String role : List.of("ADMIN", "OPERATEUR", "TECHNICIEN", "DIRECTION")) {
            mvc.perform(get("/api/porteurs/" + CODE).with(role(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pannesSimulees", contains("BATTERIE", "RESEAU")));
        }
        mvc.perform(get("/api/porteurs").with(role("ADMIN")))
                .andExpect(jsonPath("$[0].pannesSimulees", contains("BATTERIE", "RESEAU")));
    }

    @Test
    void unResponsableDeFilialeNeVoitPasLesPannesSimulees() throws Exception {
        for (String filiale : List.of("TPUB", "AEROLINK", "SPH_AIR", "ANEO")) {
            mvc.perform(get("/api/porteurs/" + CODE).with(responsable(filiale)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pannesSimulees", empty()));
            mvc.perform(get("/api/porteurs").with(responsable(filiale)))
                    .andExpect(jsonPath("$[0].pannesSimulees", empty()));
        }
    }

    @Test
    void uneEcritureObsoleteEstRefuseeAuLieuDEcraserLautre() {
        var a = porteurs.findById(CODE).orElseThrow();
        var b = porteurs.findById(CODE).orElseThrow();   // même version que a
        a.appliquerEtatPanneSimulee("ECRAN", true);
        porteurs.saveAndFlush(a);
        b.noterReglages(true, "PROMO");
        assertThrows(OptimisticLockingFailureException.class, () -> porteurs.saveAndFlush(b));
        assertEquals(List.of("BATTERIE", "ECRAN", "RESEAU"), porteurs.findById(CODE).orElseThrow().getPannesSimulees());
    }

    @Test
    void leReessaiRejoueAvecLEtatAJour() {
        AtomicInteger essais = new AtomicInteger();
        String resultat = ReessaiOptimiste.executer(() -> {
            if (essais.incrementAndGet() < 3) {
                throw new OptimisticLockingFailureException("conflit");
            }
            return "ok";
        });
        assertEquals("ok", resultat);
        assertEquals(3, essais.get());
        assertThrows(OptimisticLockingFailureException.class, () -> ReessaiOptimiste.executer(() -> {
            throw new OptimisticLockingFailureException("toujours en conflit");
        }));
    }

    /**
     * Une mesure (sans état explicite de pannes) et des événements de panne arrivent en même temps sur le même Porteur :
     * à la fin, l'état de pannes vient des événements ET la dernière batterie vient des mesures, rien n'est perdu.
     */
    @Test
    void mesuresEtEvenementsConcurrentsNeSePerdentPas() throws Exception {
        int tours = 40;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch depart = new CountDownLatch(1);
        Future<?> mesuresEnCours = pool.submit(() -> {
            depart.await();
            for (int i = 1; i <= tours; i++) {
                double batterie = 60 + i * 0.1;
                ReessaiOptimiste.executer(() -> service.enregistrer(mesure(batterie, null)));
            }
            return null;
        });
        Future<?> evenementsEnCours = pool.submit(() -> {
            depart.await();
            for (int i = 1; i <= 7; i++) {   // 7 (impair) : le dernier événement active ECRAN
                boolean actif = i % 2 == 1;   // dernier tour impair : ECRAN actif à la fin
                ReessaiOptimiste.executer(() -> porteurs.findById(CODE).ifPresent(p -> {
                    p.appliquerEtatPanneSimulee("ECRAN", actif);
                    porteurs.save(p);
                }));
                Thread.sleep(150);   // événements rares et espacés, plus que la durée d'une mesure (sinon l'écrivain lent est affamé)
            }
            return null;
        });
        depart.countDown();
        mesuresEnCours.get();
        evenementsEnCours.get();
        pool.shutdown();

        var p = porteurs.findById(CODE).orElseThrow();
        assertEquals(60 + tours * 0.1, p.getBatteriePct(), 1e-9, "la dernière mesure est conservée");
        assertEquals(List.of("BATTERIE", "ECRAN", "RESEAU"), p.getPannesSimulees(),
                "le dernier événement (ECRAN actif) est conservé");
    }
}
