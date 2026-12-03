package tn.tukhnanutha.alertes.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.domaine.StatutParc;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Statut administratif connu de chaque Porteur, reconstruit en mémoire à chaque démarrage
 * en relisant le topic « parc » (persistant dans Kafka).
 */
@Component
public class RegistreParc {

    private static final Logger log = LoggerFactory.getLogger(RegistreParc.class);

    private final Map<String, StatutParc> statuts = new ConcurrentHashMap<>();

    public void enregistrer(String code, StatutParc statut) {
        if (statuts.put(code, statut) == null) {
            log.info("Registre du parc : {} Porteur(s) connu(s)", statuts.size());
        }
    }

    public void oublier(String code) {
        statuts.remove(code);
    }

    /**
     * Un Porteur encore inconnu (registre en cours de relecture) est surveillé :
     * mieux vaut une alerte de trop qu'une panne manquée. La Télémétrie a déjà écarté les codes non enregistrés.
     */
    public boolean alertesAutorisees(String code) {
        StatutParc statut = statuts.get(code);
        return statut == null || statut.autoriseLesAlertes();
    }

    public void vider() {
        statuts.clear();
    }
}
