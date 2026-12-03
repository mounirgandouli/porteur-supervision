package tn.tukhnanutha.campagnes.diffusion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.tukhnanutha.campagnes.CampagnesProperties;
import tn.tukhnanutha.campagnes.commande.EnvoiCommandes;
import tn.tukhnanutha.campagnes.depot.CommandeDiffusionEntite;
import tn.tukhnanutha.campagnes.depot.CommandeDiffusionRepository;
import tn.tukhnanutha.campagnes.domaine.Campagne;
import tn.tukhnanutha.campagnes.domaine.DecisionEnvoi;
import tn.tukhnanutha.campagnes.domaine.DecisionEnvoi.EssaiPrecedent;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.domaine.EtatEcran;
import tn.tukhnanutha.campagnes.domaine.PlanDiffusion;
import tn.tukhnanutha.campagnes.parc.RegistreParc;
import tn.tukhnanutha.campagnes.service.CampagneService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Diffusion automatique par « état voulu / état observé » : toutes les 5 s, le contenu voulu de chaque écran (début et fin
 * de créneau, suspension, fin de campagne) est comparé au contenu mesuré, et une commande CHANGER_CONTENU_ECRAN est
 * envoyée en cas d'écart. Début et fin de créneau sont donc un seul mécanisme, repris tant que l'écart dure.
 */
@Component
public class ReconciliationDiffusion {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ReconciliationDiffusion.class);
    private static final Set<String> TERMINES = Set.of("EXECUTEE", "ECHOUEE", "EXPIREE");

    private final CampagneService campagnes;
    private final EtatEcrans etats;
    private final RegistreParc registre;
    private final HorlogeDiffusion horlogeDiffusion;
    private final EnvoiCommandes envoi;
    private final CommandeDiffusionRepository traces;
    private final TransactionTemplate transaction;
    private final Clock horloge;
    private final ZoneId fuseau;
    private final Duration peremption;
    private final Duration base;
    private final Duration plafond;
    private final Duration anticipation;
    private final Map<String, EssaiPrecedent> essais = new HashMap<>();

    public ReconciliationDiffusion(CampagneService campagnes, EtatEcrans etats, RegistreParc registre,
                                   HorlogeDiffusion horlogeDiffusion, EnvoiCommandes envoi,
                                   CommandeDiffusionRepository traces, PlatformTransactionManager gestionnaire,
                                   Clock horloge, CampagnesProperties proprietes,
                                   @Value("${campagnes.diffusion.peremption-mesure:PT60S}") Duration peremption,
                                   @Value("${campagnes.diffusion.delai-nouvel-essai:PT60S}") Duration base,
                                   @Value("${campagnes.diffusion.delai-maximal:PT300S}") Duration plafond,
                                   @Value("${campagnes.diffusion.anticipation:PT8S}") Duration anticipation) {
        this.campagnes = campagnes;
        this.etats = etats;
        this.registre = registre;
        this.horlogeDiffusion = horlogeDiffusion;
        this.envoi = envoi;
        this.traces = traces;
        this.transaction = new TransactionTemplate(gestionnaire);
        this.horloge = horloge;
        this.fuseau = ZoneId.of(proprietes.fuseau());
        this.peremption = peremption;
        this.base = base;
        this.plafond = plafond;
        this.anticipation = anticipation;
    }

    @Scheduled(fixedDelayString = "${campagnes.diffusion.periode-ms:5000}", initialDelay = 10000)
    public void planifie() {
        try {
            reconcilier();
        } catch (RuntimeException e) {
            JOURNAL.warn("Réconciliation de la diffusion interrompue : {}", e.toString());
        }
    }

    /** Une passe ; retourne le nombre de commandes envoyées. */
    public synchronized int reconcilier() {
        Instant maintenant = horloge.instant();
        suivreCommandesOuvertes(maintenant);
        Optional<LocalTime> heure = horlogeDiffusion.heureA(maintenant);
        if (heure.isEmpty()) {
            return 0; // simulateur muet : pas de créneau, donc aucune commande
        }
        LocalDate jour = LocalDate.now(horloge.withZone(fuseau));
        // Le début d'un créneau est anticipé de la latence mesurée de la commande (la fin ne l'est pas : le contenu
        // reste affiché jusqu'à la dernière minute du créneau). Voir docs/campagnes.md.
        LocalTime heureAnticipee = heure.get().plus(horlogeDiffusion.avance(maintenant, anticipation));
        List<Campagne> enCours = campagnes.campagnesEnCours();

        Set<String> candidats = new HashSet<>();
        enCours.forEach(c -> candidats.addAll(c.ecransFiges()));
        // un écran qui affiche encore une campagne (suspendue, terminée) doit être ramené au contenu par défaut
        for (EcranParc p : registre.tous()) {
            EtatEcran e = etats.etatDe(p.code());
            if (e != null && e.contenuEcran() != null && e.contenuEcran().startsWith("camp-")) {
                candidats.add(p.code());
            }
        }
        int envoyees = 0;
        for (String code : candidats) {
            EtatEcran etat = etats.etatDe(code);
            if (etat == null) {
                continue;
            }
            Optional<Campagne> voulue = PlanDiffusion.campagneAttendue(code, jour, heure.get(), enCours)
                    .or(() -> PlanDiffusion.campagneAttendue(code, jour, heureAnticipee, enCours));
            String contenu = voulue.map(c -> PlanDiffusion.contenuId(c.id())).orElse(PlanDiffusion.CONTENU_PAR_DEFAUT);
            if (!DecisionEnvoi.envoyer(etat, contenu, essais.get(code), maintenant, peremption, base, plafond)) {
                continue;
            }
            EssaiPrecedent avant = essais.get(code);
            int tentatives = avant != null && contenu.equals(avant.contenuVoulu()) ? avant.tentatives() + 1 : 1;
            essais.put(code, new EssaiPrecedent(contenu, maintenant, tentatives));
            envoyer(code, contenu, voulue.map(Campagne::id).orElse(null), maintenant);
            envoyees++;
        }
        essais.keySet().removeIf(code -> !candidats.contains(code));
        return envoyees;
    }

    private void envoyer(String code, String contenu, Long campagneId, Instant maintenant) {
        try {
            var r = envoi.changerContenu(code, contenu);
            tracer(new CommandeDiffusionEntite(campagneId, code, contenu, r.id(),
                    r.statut() == null ? "ENVOYEE" : r.statut(), null, maintenant));
            JOURNAL.info("Contenu {} demandé à {} (commande {})", contenu, code, r.id());
        } catch (EnvoiCommandes.CommandeRefuseeException e) {
            tracer(new CommandeDiffusionEntite(campagneId, code, contenu, null, "REFUSEE", e.getMessage(), maintenant));
            JOURNAL.info("Contenu {} refusé pour {} : {}", contenu, code, e.getMessage());
        } catch (EnvoiCommandes.CommandesIndisponiblesException | IllegalStateException e) {
            tracer(new CommandeDiffusionEntite(campagneId, code, contenu, null, "INJOIGNABLE", e.getMessage(), maintenant));
            JOURNAL.warn("Service Commandes indisponible pour {} : {}", code, e.getMessage());
        }
    }

    private void tracer(CommandeDiffusionEntite t) {
        transaction.executeWithoutResult(s -> traces.save(t));
    }

    /** Met à jour le statut des commandes encore ouvertes (audit et rapport) ; une panne de lecture est sans effet. */
    private void suivreCommandesOuvertes(Instant maintenant) {
        try {
            transaction.executeWithoutResult(s -> {
                for (CommandeDiffusionEntite t : traces.findTop50ByStatutInOrderByIdAsc(CommandeDiffusionEntite.OUVERTS)) {
                    if (t.getCommandeId() == null) {
                        continue;
                    }
                    envoi.statut(t.getCommandeId()).ifPresent(statut -> {
                        if (!statut.equals(t.getStatut()) && (TERMINES.contains(statut) || CommandeDiffusionEntite.OUVERTS
                                .contains(statut))) {
                            t.mettreAJour(statut, null, maintenant);
                        }
                    });
                }
            });
        } catch (RuntimeException e) {
            JOURNAL.debug("Suivi des commandes impossible : {}", e.toString());
        }
    }
}
