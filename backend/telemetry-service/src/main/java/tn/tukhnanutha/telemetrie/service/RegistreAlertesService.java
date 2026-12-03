package tn.tukhnanutha.telemetrie.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.diffusion.ChangementStatut;
import tn.tukhnanutha.telemetrie.diffusion.EvenementAlerteRecu;
import tn.tukhnanutha.telemetrie.domaine.AlerteActive;
import tn.tukhnanutha.telemetrie.domaine.EvaluateurStatut;
import tn.tukhnanutha.telemetrie.domaine.Porteur;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.StatutPorteur;

import java.time.Clock;

/**
 * Tient à jour les alertes actives reçues du service Alertes et recalcule aussitôt le statut du Porteur :
 * le statut DEGRADE suit l'ouverture et la résolution des alertes, sans attendre la mesure suivante.
 */
@Service
public class RegistreAlertesService {

    private static final Logger log = LoggerFactory.getLogger(RegistreAlertesService.class);

    private final AlerteActiveRepository alertes;
    private final PorteurRepository porteurs;
    private final EvaluateurStatut evaluateur;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;

    public RegistreAlertesService(AlerteActiveRepository alertes, PorteurRepository porteurs,
                                  EvaluateurStatut evaluateur, ApplicationEventPublisher evenements, Clock horloge) {
        this.alertes = alertes;
        this.porteurs = porteurs;
        this.evaluateur = evaluateur;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    @Transactional
    public void appliquer(EvenementAlerteRecu evenement) {
        var a = evenement.alerte();
        if (a == null || a.id() == null || a.porteurCode() == null) {
            // ancien format du topic (alerte seule, sans enveloppe) : rien d'exploitable
            return;
        }
        if (a.estActive()) {
            alertes.save(new AlerteActive(a.id(), a.porteurCode(), a.metrique(), a.severite(), a.message(), a.ouverteAt()));
        } else if (alertes.existsById(a.id())) {
            alertes.deleteById(a.id());
        }
        porteurs.findById(a.porteurCode()).ifPresent(this::reevaluer);
    }

    /**
     * Recalcule EN_SERVICE / DEGRADE et les raisons. Un Porteur HORS_LIGNE le reste jusqu'à son prochain message ;
     * un Porteur qui n'a jamais émis n'a pas encore de statut à montrer.
     */
    void reevaluer(Porteur porteur) {
        if (porteur.getDerniereMesureAt() == null || porteur.getStatut() == StatutPorteur.HORS_LIGNE) {
            return;
        }
        StatutPorteur ancien = porteur.getStatut();
        var evaluation = evaluateur.evaluer(alertes.findByPorteurCode(porteur.getCode()),
                porteur.getStatutParc() == StatutParc.EN_MAINTENANCE);
        porteur.appliquerEvaluation(evaluation);
        if (ancien != evaluation.statut()) {
            log.info("{} : {} -> {} {}", porteur.getCode(), ancien, evaluation.statut(), evaluation.raisons());
            evenements.publishEvent(new ChangementStatut(porteur.getCode(), ancien, evaluation.statut(),
                    evaluation.raisons(), horloge.instant()));
        }
    }
}
