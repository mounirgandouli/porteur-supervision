package tn.tukhnanutha.alertes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.dto.AlerteDto;
import tn.tukhnanutha.alertes.dto.EvenementAlerte;
import tn.tukhnanutha.alertes.kafka.PublicateurAlertes;

import org.springframework.data.domain.Pageable;

/**
 * Au démarrage, republie chaque alerte active sur le topic « alertes » (MISE_A_JOUR).
 * Les consommateurs appliquent ces messages de façon idempotente : le service Télémétrie retrouve ainsi
 * les alertes qu'il aurait manquées (base vidée, message perdu, ancien format du topic).
 */
@Component
@Order(2)
public class ResynchronisationAlertes implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ResynchronisationAlertes.class);

    private final AlerteRepository alertes;
    private final PublicateurAlertes publicateur;

    public ResynchronisationAlertes(AlerteRepository alertes, PublicateurAlertes publicateur) {
        this.alertes = alertes;
        this.publicateur = publicateur;
    }

    @Override
    public void run(ApplicationArguments args) {
        republierLesAlertesActives();
    }

    @Transactional(readOnly = true)
    public int republierLesAlertesActives() {
        var actives = alertes.findByStatutInOrderByOuverteAtDesc(StatutAlerte.ACTIFS, Pageable.unpaged());
        actives.forEach(a -> publicateur.publier(EvenementAlerte.miseAJour(AlerteDto.depuis(a))));
        log.info("{} alerte(s) active(s) republiée(s) sur le topic alertes", actives.size());
        return actives.size();
    }
}
