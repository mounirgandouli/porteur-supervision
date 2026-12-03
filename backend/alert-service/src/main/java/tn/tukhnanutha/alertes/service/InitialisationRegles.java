package tn.tukhnanutha.alertes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.alertes.depot.RegleAlerteRepository;
import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.domaine.Operateur;
import tn.tukhnanutha.alertes.domaine.RegleAlerte;
import tn.tukhnanutha.alertes.domaine.Severite;

import java.util.List;

/**
 * Insère les règles par défaut au démarrage, seulement si aucune règle n'existe :
 * les modifications faites ensuite dans l'interface ne sont jamais écrasées.
 */
@Component
@Order(1)
public class InitialisationRegles implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialisationRegles.class);

    private final RegleAlerteRepository regles;

    public InitialisationRegles(RegleAlerteRepository regles) {
        this.regles = regles;
    }

    @Override
    public void run(ApplicationArguments args) {
        installerSiVide();
    }

    @Transactional
    public void installerSiVide() {
        if (regles.count() > 0) {
            return;
        }
        List<RegleAlerte> parDefaut = List.of(
                new RegleAlerte("Batterie faible", Metrique.BATTERIE_PCT, Operateur.INFERIEUR, 20, Severite.MAJEURE, true),
                new RegleAlerte("Batterie critique", Metrique.BATTERIE_PCT, Operateur.INFERIEUR, 10, Severite.CRITIQUE, true),
                new RegleAlerte("Écran éteint", Metrique.ECRAN_ACTIF, Operateur.EGAL, 0, Severite.MAJEURE, true),
                new RegleAlerte("Débit faible", Metrique.DEBIT_MBPS, Operateur.INFERIEUR, 5, Severite.MINEURE, true),
                new RegleAlerte("Porteur hors ligne", Metrique.HORS_LIGNE, Operateur.EGAL, 1, Severite.CRITIQUE, true));
        regles.saveAll(parDefaut);
        log.info("{} règles d'alerte par défaut installées", parDefaut.size());
    }
}
