package tn.tukhnanutha.campagnes.parc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.campagnes.domaine.EcranParc;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Registre en mémoire, alimenté par le consommateur du topic « parc ». */
@Component
public class RegistreParcMemoire implements RegistreParc {

    private static final Logger log = LoggerFactory.getLogger(RegistreParcMemoire.class);

    private final Map<String, EcranParc> porteurs = new ConcurrentHashMap<>();

    public void enregistrer(EcranParc porteur) {
        if (porteurs.put(porteur.code(), porteur) == null) {
            log.info("Registre du parc : {} écran(s) connu(s)", porteurs.size());
        }
    }

    public void retirer(String code) {
        porteurs.remove(code);
    }

    public void vider() {
        porteurs.clear();
    }

    @Override
    public Collection<EcranParc> tous() {
        return porteurs.values();
    }

    @Override
    public Optional<EcranParc> trouver(String code) {
        return Optional.ofNullable(porteurs.get(code));
    }
}
