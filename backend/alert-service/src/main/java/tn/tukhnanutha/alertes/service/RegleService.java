package tn.tukhnanutha.alertes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.RegleAlerte;
import tn.tukhnanutha.alertes.domaine.Severite;
import tn.tukhnanutha.alertes.dto.DemandeRegle;
import tn.tukhnanutha.alertes.dto.RegleDto;

import java.util.List;

/** Gestion des règles d'alerte. Un nouveau seuil s'applique dès la mesure suivante. */
@Service
public class RegleService {

    private static final Logger log = LoggerFactory.getLogger(RegleService.class);

    private final RegleAlerteRepository regles;
    private final AlerteService alertes;

    public RegleService(RegleAlerteRepository regles, AlerteService alertes) {
        this.regles = regles;
        this.alertes = alertes;
    }

    @Transactional(readOnly = true)
    public List<RegleDto> lister() {
        return regles.findAllByOrderByIdAsc().stream().map(RegleDto::depuis).toList();
    }

    @Transactional(readOnly = true)
    public RegleDto trouver(Long id) {
        return RegleDto.depuis(charger(id));
    }

    @Transactional
    public RegleDto creer(DemandeRegle d) {
        RegleAlerte regle = regles.save(new RegleAlerte(d.nom().trim(), d.metrique(), d.operateur(), d.seuil(),
                d.severite(), d.active()));
        log.info("Règle {} créée : {} {} ({})", regle.getId(), regle.getNom(), regle.condition(), regle.getSeverite());
        return RegleDto.depuis(regle);
    }

    @Transactional
    public RegleDto modifier(Long id, DemandeRegle d) {
        RegleAlerte regle = charger(id);
        boolean etaitActive = regle.isActive();
        Severite ancienneSeverite = regle.getSeverite();
        regle.modifier(d.nom().trim(), d.metrique(), d.operateur(), d.seuil(), d.severite(), d.active());
        log.info("Règle {} modifiée : {} {} ({}, {})", id, regle.getNom(), regle.condition(), regle.getSeverite(),
                regle.isActive() ? "active" : "inactive");
        if (etaitActive && !regle.isActive()) {
            alertes.resoudreAlertesDeLaRegle(id, "Règle désactivée");
        } else if (ancienneSeverite != regle.getSeverite()) {
            alertes.changerSeverite(id, regle.getSeverite());
        }
        return RegleDto.depuis(regle);
    }

    /** Les alertes déjà levées par la règle restent dans l'historique (nom de la règle recopié). */
    @Transactional
    public void supprimer(Long id) {
        RegleAlerte regle = charger(id);
        alertes.resoudreAlertesDeLaRegle(id, "Règle supprimée");
        regles.delete(regle);
        log.info("Règle {} supprimée : {}", id, regle.getNom());
    }

    private RegleAlerte charger(Long id) {
        return regles.findById(id).orElseThrow(() -> new RegleIntrouvableException(id));
    }
}
