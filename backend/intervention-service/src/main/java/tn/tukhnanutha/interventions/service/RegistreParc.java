package tn.tukhnanutha.interventions.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.interventions.domaine.StatutParc;

import java.util.Map;
import java.util.Optional;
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

    public Optional<StatutParc> statut(String code) {
        return Optional.ofNullable(statuts.get(code));
    }

    public void vider() {
        statuts.clear();
    }
}
