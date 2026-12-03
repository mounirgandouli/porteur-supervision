package tn.tukhnanutha.campagnes.diffusion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.tukhnanutha.campagnes.CampagnesProperties;
import tn.tukhnanutha.campagnes.depot.DiffusionCumulEntite;
import tn.tukhnanutha.campagnes.depot.DiffusionCumulRepository;
import tn.tukhnanutha.campagnes.depot.InterruptionEntite;
import tn.tukhnanutha.campagnes.depot.InterruptionRepository;
import tn.tukhnanutha.campagnes.domaine.Campagne;
import tn.tukhnanutha.campagnes.domaine.CauseInterruption;
import tn.tukhnanutha.campagnes.domaine.CumulDiffusion;
import tn.tukhnanutha.campagnes.domaine.EtatEcran;
import tn.tukhnanutha.campagnes.domaine.EvaluateurDiffusion;
import tn.tukhnanutha.campagnes.domaine.PlanDiffusion;
import tn.tukhnanutha.campagnes.domaine.StatutCampagne;
import tn.tukhnanutha.campagnes.domaine.SuiviInterruption;
import tn.tukhnanutha.campagnes.kafka.PublicateurCampagnes;
import tn.tukhnanutha.campagnes.kafka.PublicateurCampagnes.EvenementInterruption;
import tn.tukhnanutha.campagnes.service.CampagneService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Preuve de diffusion : toutes les 5 s, pour chaque écran d'une campagne en cours dont un créneau est actif, le temps
 * prévu est compté, et le temps diffusé seulement si le Porteur est EN_SERVICE, en ligne, écran allumé et affichant le
 * contenu de la campagne (la mesure fait foi, pas la commande). Les interruptions sont enregistrées avec cause et
 * durées ; une extinction d'écran qui dure est signalée au service Incidents (BF11).
 */
@Component
public class PreuveDiffusion {

    private static final Logger JOURNAL = LoggerFactory.getLogger(PreuveDiffusion.class);

    /** État en mémoire d'un couple (campagne, écran). */
    private static final class Suivi {
        DiffusionCumulEntite ligne;
        CumulDiffusion cumul;
        final SuiviInterruption interruptions;
        Long interruptionId;
        boolean notifiee;

        Suivi(double minimaleSimS) {
            this.interruptions = new SuiviInterruption(minimaleSimS);
        }
    }

    private final CampagneService campagnes;
    private final EtatEcrans etats;
    private final HorlogeDiffusion horlogeDiffusion;
    private final DiffusionCumulRepository cumuls;
    private final InterruptionRepository interruptions;
    private final PublicateurCampagnes publicateur;
    private final TransactionTemplate transaction;
    private final Clock horloge;
    private final ZoneId fuseau;
    private final Duration peremption;
    private final Duration confirmationIncident;
    private final double interruptionMinimaleS;
    private final Map<String, Suivi> suivis = new HashMap<>();
    private Instant dernierPas;

    public PreuveDiffusion(CampagneService campagnes, EtatEcrans etats, HorlogeDiffusion horlogeDiffusion,
                           DiffusionCumulRepository cumuls, InterruptionRepository interruptions,
                           PublicateurCampagnes publicateur, PlatformTransactionManager gestionnaire, Clock horloge,
                           CampagnesProperties proprietes,
                           @Value("${campagnes.diffusion.peremption-mesure:PT60S}") Duration peremption,
                           @Value("${campagnes.incident.delai-confirmation:PT30S}") Duration confirmationIncident,
                           @Value("${campagnes.diffusion.interruption-minimale-s:30}") double interruptionMinimaleS) {
        this.campagnes = campagnes;
        this.etats = etats;
        this.horlogeDiffusion = horlogeDiffusion;
        this.cumuls = cumuls;
        this.interruptions = interruptions;
        this.publicateur = publicateur;
        this.transaction = new TransactionTemplate(gestionnaire);
        this.horloge = horloge;
        this.fuseau = ZoneId.of(proprietes.fuseau());
        this.peremption = peremption;
        this.confirmationIncident = confirmationIncident;
        this.interruptionMinimaleS = interruptionMinimaleS;
    }

    /** Une interruption restée ouverte lors d'un arrêt du service est close au démarrage (suivi perdu). */
    @EventListener(ApplicationReadyEvent.class)
    public void fermerInterruptionsOrphelines() {
        try {
            Instant maintenant = horloge.instant();
            transaction.executeWithoutResult(s -> interruptions.findByFinIsNull().forEach(i -> {
                i.clore(maintenant.isBefore(i.getDebut()) ? i.getDebut() : maintenant, 0);
                interruptions.save(i);
            }));
        } catch (RuntimeException e) {
            JOURNAL.warn("Interruptions orphelines non closes : {}", e.toString());
        }
    }

    @Scheduled(fixedDelayString = "${campagnes.diffusion.periode-ms:5000}", initialDelay = 12000)
    public void planifie() {
        try {
            evaluer();
        } catch (RuntimeException e) {
            JOURNAL.warn("Évaluation de la diffusion interrompue : {}", e.toString());
        }
    }

    /** Un pas de mesure ; retourne le nombre de couples (campagne, écran) évalués dans un créneau. */
    public synchronized int evaluer() {
        Instant maintenant = horloge.instant();
        Instant avant = dernierPas;
        dernierPas = maintenant;
        Optional<LocalTime> heure = horlogeDiffusion.heureA(maintenant);
        if (avant == null || heure.isEmpty()) {
            return 0; // première passe, ou simulateur muet : on ne compte rien
        }
        double dt = horlogeDiffusion.secondesEcoulees(avant, maintenant);
        LocalDate jour = LocalDate.now(horloge.withZone(fuseau));
        List<CampagneService.Vue> vues = campagnes.lister(Optional.of(StatutCampagne.EN_COURS), Optional.empty(),
                Optional.empty());
        List<Campagne> enCours = vues.stream().map(CampagneService.Vue::campagne).toList();
        List<EvenementInterruption> aPublier = new ArrayList<>();
        Set<String> actives = new HashSet<>();
        int evalues = 0;
        for (CampagneService.Vue vue : vues) {
            Campagne c = vue.campagne();
            boolean creneau = c.periode().contient(jour) && c.creneaux().stream().anyMatch(cr -> cr.contient(heure.get()));
            String contenu = PlanDiffusion.contenuId(c.id());
            for (String code : c.ecransFiges()) {
                String cle = c.id() + "|" + code;
                actives.add(cle);
                Suivi s = suivis.computeIfAbsent(cle, k -> charger(c.id(), code));
                boolean attendue = creneau && PlanDiffusion.campagneAttendue(code, jour, heure.get(), enCours)
                        .map(autre -> autre.id().equals(c.id())).orElse(false);
                if (!attendue) {
                    appliquer(s, s.interruptions.horsCreneau(maintenant, s.cumul.prevuS()), c, vue.annonceurNom(),
                            code, aPublier);
                    continue;
                }
                evalues++;
                EtatEcran etat = etats.etatDe(code);
                Optional<CauseInterruption> cause = etat == null ? Optional.of(CauseInterruption.MAINTENANCE)
                        : EvaluateurDiffusion.evaluer(etat, contenu, maintenant, peremption);
                s.cumul.ajouter(dt, cause, etat == null ? 0 : etat.utilisateursWifi());
                appliquer(s, s.interruptions.suivre(cause, maintenant, s.cumul.prevuS()), c, vue.annonceurNom(), code,
                        aPublier);
                confirmer(s, c, vue.annonceurNom(), code, maintenant, aPublier);
            }
        }
        // campagnes qui ne sont plus en cours (suspendues, terminées) : leurs interruptions ouvertes sont closes
        for (Map.Entry<String, Suivi> e : suivis.entrySet()) {
            if (!actives.contains(e.getKey())) {
                Suivi s = e.getValue();
                appliquer(s, s.interruptions.horsCreneau(maintenant, s.cumul.prevuS()), null, null,
                        e.getKey().substring(e.getKey().indexOf('|') + 1), aPublier);
            }
        }
        enregistrer(maintenant);
        aPublier.forEach(publicateur::publier);
        return evalues;
    }

    private Suivi charger(long campagneId, String code) {
        Suivi s = new Suivi(interruptionMinimaleS);
        s.ligne = cumuls.findByCampagneIdAndPorteurCode(campagneId, code)
                .orElseGet(() -> new DiffusionCumulEntite(campagneId, code));
        s.cumul = s.ligne.versDomaine();
        return s;
    }

    private void enregistrer(Instant maintenant) {
        transaction.executeWithoutResult(t -> {
            for (Suivi s : suivis.values()) {
                s.ligne.ecrire(s.cumul, maintenant);
                s.ligne = cumuls.save(s.ligne);
            }
        });
    }

    private void appliquer(Suivi s, List<SuiviInterruption.Transition> transitions, Campagne c, String annonceur,
                           String code, List<EvenementInterruption> aPublier) {
        for (SuiviInterruption.Transition t : transitions) {
            if (t.type() == SuiviInterruption.Type.DEBUT) {
                InterruptionEntite i = new InterruptionEntite(s.ligne.getCampagneId(), code, t.cause(), t.debut());
                s.interruptionId = transaction.execute(st -> interruptions.save(i).getId());
                s.notifiee = false;
            } else if (s.interruptionId != null) {
                Long id = s.interruptionId;
                transaction.executeWithoutResult(st -> interruptions.findById(id).ifPresent(i -> {
                    if (t.listee()) {
                        i.clore(t.fin(), t.dureeSimS());
                        interruptions.save(i);
                    } else {
                        interruptions.delete(i); // micro-coupure : comptée dans le temps perdu, non listée
                    }
                }));
                if (s.notifiee && t.cause().declencheIncident()) {
                    aPublier.add(new EvenementInterruption(EvenementInterruption.FIN, id, code, s.ligne.getCampagneId(),
                            c == null ? "" : c.titre(), annonceur == null ? "" : annonceur, t.cause(), t.debut(), t.fin()));
                }
                s.interruptionId = null;
                s.notifiee = false;
            }
        }
    }

    /** Une extinction d'écran qui dure plus que le délai de confirmation est signalée une seule fois (BF11). */
    private void confirmer(Suivi s, Campagne c, String annonceur, String code, Instant maintenant,
                           List<EvenementInterruption> aPublier) {
        Optional<CauseInterruption> ouverte = s.interruptions.interruptionOuverte();
        if (ouverte.isPresent() && ouverte.get().declencheIncident() && !s.notifiee && s.interruptionId != null
                && !maintenant.isBefore(s.interruptions.debutInterruptionOuverte().plus(confirmationIncident))) {
            s.notifiee = true;
            aPublier.add(new EvenementInterruption(EvenementInterruption.DEBUT, s.interruptionId, code, c.id(),
                    c.titre(), annonceur, ouverte.get(), s.interruptions.debutInterruptionOuverte(), null));
        }
    }

    /** Oublie l'état en mémoire (tests). */
    public synchronized void reinitialiser() {
        suivis.clear();
        dernierPas = null;
    }
}
