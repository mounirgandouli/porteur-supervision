package tn.tukhnanutha.incidents.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.incidents.depot.ParametreSlaRepository;
import tn.tukhnanutha.incidents.domaine.ConfigurationSla;
import tn.tukhnanutha.incidents.domaine.DelaisSla;
import tn.tukhnanutha.incidents.domaine.ParametreSla;
import tn.tukhnanutha.incidents.domaine.Priorite;

import java.util.EnumMap;
import java.util.Map;

/** Délais SLA par priorité : lus en base, valeurs initiales insérées seulement si la table est vide. */
@Service
public class ServiceSla implements ApplicationRunner {

    private final ParametreSlaRepository parametres;

    public ServiceSla(ParametreSlaRepository parametres) {
        this.parametres = parametres;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        initialiser();
    }

    @Transactional
    public void initialiser() {
        if (parametres.count() > 0) {
            return;
        }
        ConfigurationSla defaut = ConfigurationSla.parDefaut();
        for (Priorite p : Priorite.values()) {
            parametres.save(new ParametreSla(p, defaut.delais(p)));
        }
    }

    /** Nouveaux délais d'une priorité : ils s'appliquent aux échéances calculées à partir de maintenant. */
    @Transactional
    public void modifier(Priorite priorite, DelaisSla delais) {
        ParametreSla p = parametres.findById(priorite).orElseGet(() -> new ParametreSla(priorite, delais));
        p.modifier(delais);
        parametres.save(p);
    }

    @Transactional(readOnly = true)
    public ConfigurationSla courante() {
        ConfigurationSla defaut = ConfigurationSla.parDefaut();
        Map<Priorite, DelaisSla> m = new EnumMap<>(Priorite.class);
        for (Priorite p : Priorite.values()) {
            m.put(p, defaut.delais(p));
        }
        parametres.findAll().forEach(p -> m.put(p.getPriorite(), p.delais()));
        return ConfigurationSla.depuis(m);
    }
}
