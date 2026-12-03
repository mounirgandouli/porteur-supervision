package tn.tukhnanutha.alertes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.Alerte;
import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.domaine.MoteurRegles;
import tn.tukhnanutha.alertes.domaine.PerimetreAlertes;
import tn.tukhnanutha.alertes.domaine.RegleAlerte;
import tn.tukhnanutha.alertes.domaine.ReglePreventive;
import tn.tukhnanutha.alertes.domaine.Severite;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.dto.AlerteDto;
import tn.tukhnanutha.alertes.dto.EvenementAlerte;
import tn.tukhnanutha.alertes.kafka.ChangementStatut;
import tn.tukhnanutha.alertes.kafka.EvenementParc;
import tn.tukhnanutha.alertes.kafka.InterventionRecue;
import tn.tukhnanutha.alertes.kafka.MesureRecue;
import tn.tukhnanutha.alertes.kafka.PredictionRecue;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Applique les règles aux mesures et statuts reçus et gère le cycle de vie des alertes.
 * Chaque création ou changement lève un EvenementAlerte, diffusé après le commit (WebSocket, Kafka).
 */
@Service
public class AlerteService {

    private static final Logger log = LoggerFactory.getLogger(AlerteService.class);
    private static final int LIMITE_MAX = 500;

    private final AlerteRepository alertes;
    private final RegleAlerteRepository regles;
    private final MoteurRegles moteur;
    private final RegistreParc registre;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    @org.springframework.beans.factory.annotation.Value("${ia.validite-prediction-secondes:${IA_VALIDITE_PREDICTION_S:60}}")
    private long validitePredictionSecondes;
    /** Silence de l'IA au bout duquel l'alerte préventive devient « indisponible » ; résolue au double (IA_SILENCE_MIN). */
    @org.springframework.beans.factory.annotation.Value("${ia.silence-minutes:${IA_SILENCE_MIN:5}}")
    private long silenceMinutes;
    private final ReglePreventive reglePreventive;

    public AlerteService(AlerteRepository alertes, RegleAlerteRepository regles, MoteurRegles moteur,
                         RegistreParc registre, ApplicationEventPublisher evenements, Clock horloge,
                         ReglePreventive reglePreventive) {
        this.reglePreventive = reglePreventive;
        this.alertes = alertes;
        this.regles = regles;
        this.moteur = moteur;
        this.registre = registre;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    @Transactional
    public void traiterMesure(MesureRecue m) {
        if (!registre.alertesAutorisees(m.porteurCode())) {
            return;
        }
        evaluer(m.porteurCode(), MoteurRegles.valeursMesure(m.avecEcran(), m.batteriePct(), m.debitMbps(),
                m.consommationW(), m.temperatureC(), m.utilisateursWifi(), m.ecranActif()));
    }

    @Transactional
    public void traiterStatut(ChangementStatut changement) {
        if (!registre.alertesAutorisees(changement.porteurCode())) {
            return;
        }
        evaluer(changement.porteurCode(), MoteurRegles.valeursStatut(changement.estHorsLigne()));
    }

    /**
     * Met à jour le registre ; un Porteur qui passe en maintenance ou est retiré voit ses alertes résolues.
     * Seules les alertes ouvertes avant l'événement sont concernées : à la relecture du topic au démarrage,
     * un ancien passage en maintenance ne résout pas une alerte apparue depuis.
     */
    @Transactional
    public void appliquerEvenementParc(EvenementParc e) {
        if (e.estUneSuppression()) {
            registre.oublier(e.porteurCode());
            return;
        }
        if (e.porteur() == null || e.porteur().statut() == null) {
            return;
        }
        registre.enregistrer(e.porteurCode(), e.porteur().statut());
        if (!e.porteur().statut().autoriseLesAlertes()) {
            Instant limite = e.horodatage() != null ? e.horodatage() : horloge.instant();
            String commentaire = switch (e.porteur().statut()) {
                case EN_MAINTENANCE -> "Porteur passé en maintenance";
                default -> "Porteur retiré du parc";
            };
            resoudreAutomatiquement(alertes.findByPorteurCodeAndStatutInAndOuverteAtBefore(
                    e.porteurCode(), StatutAlerte.ACTIFS, limite), commentaire);
        }
    }

    /**
     * Fin d'une intervention liée à une alerte (BF7). L'alerte n'est pas résolue d'office : elle le sera à la mesure
     * suivante si le problème a disparu (retour dans les seuils), sinon elle reste ouverte. L'intervention est notée
     * sur l'alerte pour figurer dans le commentaire de résolution.
     */
    @Transactional
    public void appliquerIntervention(InterventionRecue intervention) {
        if (!intervention.estTermineeSurUneAlerte()) {
            return;
        }
        alertes.findById(intervention.alerteId())
                .filter(a -> a.getStatut().estActif() && a.getPorteurCode().equals(intervention.porteurCode()))
                .ifPresent(a -> {
                    a.noterIntervention(intervention.id());
                    log.info("Alerte {} : intervention {} terminée, résolution à la prochaine mesure dans les seuils",
                            a.getId(), intervention.id());
                    diffuserMiseAJour(a);
                });
    }

    /**
     * Prédiction de l'IA (BF8) : une seule alerte préventive active par Porteur, ouverte sous 3 h d'autonomie prévue ou
     * au-dessus de 70/100 de risque, résolue quand la prédiction est revenue à la normale. Elle ne remplace pas l'alerte
     * « Batterie faible », qui s'ouvrira normalement si la charge passe sous le seuil.
     */
    @Transactional
    public void traiterPrediction(PredictionRecue p) {
        if (p.porteurCode() == null || !registre.alertesAutorisees(p.porteurCode())) {
            return;
        }
        Instant maintenant = horloge.instant();
        boolean actuelle = p.estActuelle(maintenant, validitePredictionSecondes);
        Alerte active = alertes.findByPorteurCodeAndStatutIn(p.porteurCode(), StatutAlerte.ACTIFS).stream()
                .filter(Alerte::estPreventive).findFirst().orElse(null);
        boolean parAutonomie = reglePreventive.parAutonomie(p.autonomieH());
        double valeur = parAutonomie ? p.autonomieH() : p.risqueOuZero();
        switch (reglePreventive.evaluer(p.autonomieH(), p.risqueOuZero())) {
            case DECLENCHEE -> {
                if (!actuelle) {
                    ecarter(p, maintenant);
                    return;
                }
                if (active != null) {
                    active.observer(valeur, maintenant);
                    active.predictionRetablie();
                    return;
                }
                Alerte alerte = alertes.save(Alerte.preventive(p.porteurCode(),
                        ReglePreventive.metrique(p.metriqueAlerte()),
                        parAutonomie ? ReglePreventive.NOM_AUTONOMIE : ReglePreventive.NOM_RISQUE, valeur,
                        reglePreventive.message(p.autonomieH(), p.risqueOuZero(), p.explication()), maintenant));
                log.info("Alerte préventive {} ouverte : {} - {}", alerte.getId(), p.porteurCode(), alerte.getMessage());
                evenements.publishEvent(EvenementAlerte.nouvelle(AlerteDto.depuis(alerte)));
            }
            case NORMALE -> {
                if (active != null) {
                    active.observer(valeur, maintenant);
                    active.resoudre(maintenant, true, "Prédiction revenue à la normale");
                    log.info("Alerte préventive {} résolue : {}", active.getId(), p.porteurCode());
                    evenements.publishEvent(EvenementAlerte.miseAJour(AlerteDto.depuis(active)));
                }
            }
            case INCHANGEE -> {
                if (!actuelle) {
                    ecarter(p, maintenant);
                } else if (active != null) {
                    active.observer(valeur, maintenant);
                    active.predictionRetablie();
                }
            }
        }
    }

    /**
     * Silence de l'IA : sans prédiction fraîche depuis {@code silenceMinutes}, l'alerte préventive ouverte est marquée
     * « prédiction indisponible » ; si le silence dure deux fois plus longtemps, elle est résolue, avec ce motif dans
     * l'historique (la situation n'est plus confirmée : une nouvelle prédiction rouvrira une alerte si besoin).
     */
    @Transactional
    public void verifierSilenceIa() {
        Instant maintenant = horloge.instant();
        for (Alerte a : alertes.findByTypeAndStatutIn(tn.tukhnanutha.alertes.domaine.TypeAlerte.PREDICTION,
                StatutAlerte.ACTIFS)) {
            Instant derniere = a.getDerniereObservationAt() != null ? a.getDerniereObservationAt() : a.getOuverteAt();
            long silence = java.time.Duration.between(derniere, maintenant).toMinutes();
            if (silence >= 2 * silenceMinutes) {
                a.resoudre(maintenant, true, "Prédiction indisponible depuis " + silence
                        + " min : alerte clôturée sans confirmation de l'IA");
                log.info("Alerte préventive {} résolue : plus de prédiction pour {} depuis {} min",
                        a.getId(), a.getPorteurCode(), silence);
                evenements.publishEvent(EvenementAlerte.miseAJour(AlerteDto.depuis(a)));
            } else if (silence >= silenceMinutes && a.signalerPredictionIndisponible(maintenant, silence)) {
                log.info("Alerte préventive {} : prédiction indisponible pour {} depuis {} min",
                        a.getId(), a.getPorteurCode(), silence);
                evenements.publishEvent(EvenementAlerte.miseAJour(AlerteDto.depuis(a)));
            }
        }
    }

    /**
     * Une prédiction périmée n'ouvre ni n'entretient d'alerte, mais elle peut encore la résoudre (retour à la normale) :
     * sinon une IA en retard ou arrêtée laisserait l'alerte ouverte.
     */
    private void ecarter(PredictionRecue p, Instant maintenant) {
        log.debug("Prédiction périmée écartée pour {} (mesure {}, calculée {}, validité {} s, maintenant {})",
                p.porteurCode(), p.mesureLe() != null ? p.mesureLe() : p.horodatage(), p.calculeeLe(),
                validitePredictionSecondes, maintenant);
    }

    private void evaluer(String code, Map<Metrique, Double> valeurs) {
        Instant maintenant = horloge.instant();
        Map<Long, Alerte> actives = alertes.findByPorteurCodeAndStatutIn(code, StatutAlerte.ACTIFS).stream()
                .filter(a -> !a.estPreventive())
                .collect(Collectors.toMap(Alerte::getRegleId, Function.identity(), (a, b) -> a));

        for (RegleAlerte regle : regles.findByActiveTrue()) {
            Alerte active = actives.get(regle.getId());
            switch (moteur.evaluer(regle, valeurs)) {
                case DECLENCHEE -> {
                    double valeur = valeurs.get(regle.getMetrique());
                    if (active != null) {
                        active.observer(valeur, maintenant);
                    } else {
                        Alerte alerte = alertes.save(
                                new Alerte(code, regle, valeur, moteur.message(regle, valeur), maintenant));
                        log.info("Alerte {} ouverte : {} - {} ({})", alerte.getId(), code, alerte.getMessage(),
                                alerte.getSeverite());
                        evenements.publishEvent(EvenementAlerte.nouvelle(AlerteDto.depuis(alerte)));
                    }
                }
                case NORMALE -> {
                    if (active != null) {
                        double valeur = valeurs.get(regle.getMetrique());
                        String commentaire = (regle.getMetrique().estBooleenne()
                                ? "Retour à la normale"
                                : "Retour dans les seuils (" + regle.getMetrique().formater(valeur) + ")")
                                + (active.getInterventionId() != null
                                ? " après l'intervention #" + active.getInterventionId() : "");
                        active.observer(valeur, maintenant);
                        active.resoudre(maintenant, true, commentaire);
                        log.info("Alerte {} résolue : {} - {}", active.getId(), code, commentaire);
                        evenements.publishEvent(EvenementAlerte.miseAJour(AlerteDto.depuis(active)));
                    }
                }
                case NON_APPLICABLE -> {
                    // règle sur une autre source (mesure / statut) ou métrique absente (écran d'un type D)
                }
            }
        }
    }

    /**
     * @param statuts   null ou vide = tous les statuts
     * @param perimetre alertes que l'utilisateur a le droit de voir (responsable de filiale : une partie seulement)
     */
    @Transactional(readOnly = true)
    public List<AlerteDto> lister(Collection<StatutAlerte> statuts, int limite, PerimetreAlertes perimetre) {
        if (perimetre.estVide()) {
            return List.of();
        }
        var page = PageRequest.of(0, Math.max(1, Math.min(limite, LIMITE_MAX)));
        boolean tousStatuts = statuts == null || statuts.isEmpty();
        List<Alerte> liste;
        if (perimetre.estComplet()) {
            liste = tousStatuts
                    ? alertes.findAllByOrderByOuverteAtDesc(page)
                    : alertes.findByStatutInOrderByOuverteAtDesc(statuts, page);
        } else {
            liste = tousStatuts
                    ? alertes.findByMetriqueInOrderByOuverteAtDesc(perimetre.metriques(), page)
                    : alertes.findByStatutInAndMetriqueInOrderByOuverteAtDesc(statuts, perimetre.metriques(), page);
        }
        return liste.stream().map(AlerteDto::depuis).toList();
    }

    /** Une alerte hors du périmètre répond 404 comme une alerte inexistante : son existence n'est pas révélée. */
    @Transactional(readOnly = true)
    public AlerteDto trouver(Long id, PerimetreAlertes perimetre) {
        Alerte alerte = charger(id);
        if (!perimetre.inclut(alerte.getMetrique())) {
            throw new AlerteIntrouvableException(id);
        }
        return AlerteDto.depuis(alerte);
    }

    @Transactional
    public AlerteDto acquitter(Long id) {
        Alerte alerte = charger(id);
        alerte.acquitter(horloge.instant());
        return diffuserMiseAJour(alerte);
    }

    /** Résolution manuelle ; si la condition est toujours remplie, une nouvelle alerte s'ouvrira à la mesure suivante. */
    @Transactional
    public AlerteDto resoudre(Long id) {
        Alerte alerte = charger(id);
        alerte.resoudre(horloge.instant(), false, "Résolue par un opérateur");
        return diffuserMiseAJour(alerte);
    }

    @Transactional
    public AlerteDto cloturer(Long id) {
        Alerte alerte = charger(id);
        alerte.cloturer(horloge.instant());
        return diffuserMiseAJour(alerte);
    }

    /** Appelé quand une règle est désactivée ou supprimée : ses alertes actives n'ont plus de raison d'être. */
    @Transactional
    public void resoudreAlertesDeLaRegle(Long regleId, String commentaire) {
        resoudreAutomatiquement(alertes.findByRegleIdAndStatutIn(regleId, StatutAlerte.ACTIFS), commentaire);
    }

    /** La sévérité des alertes actives suit celle de leur règle. */
    @Transactional
    public void changerSeverite(Long regleId, Severite severite) {
        for (Alerte alerte : alertes.findByRegleIdAndStatutIn(regleId, StatutAlerte.ACTIFS)) {
            if (alerte.getSeverite() != severite) {
                alerte.changerSeverite(severite);
                diffuserMiseAJour(alerte);
            }
        }
    }

    private void resoudreAutomatiquement(List<Alerte> actives, String commentaire) {
        Instant maintenant = horloge.instant();
        for (Alerte alerte : actives) {
            alerte.resoudre(maintenant, true, commentaire);
            log.info("Alerte {} résolue : {} - {}", alerte.getId(), alerte.getPorteurCode(), commentaire);
            diffuserMiseAJour(alerte);
        }
    }

    private AlerteDto diffuserMiseAJour(Alerte alerte) {
        AlerteDto dto = AlerteDto.depuis(alerte);
        evenements.publishEvent(EvenementAlerte.miseAJour(dto));
        return dto;
    }

    private Alerte charger(Long id) {
        return alertes.findById(id).orElseThrow(() -> new AlerteIntrouvableException(id));
    }
}
