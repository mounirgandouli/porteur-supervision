package tn.tukhnanutha.campagnes.parc;

import tn.tukhnanutha.campagnes.domaine.EcranParc;

import java.util.Collection;
import java.util.Optional;

/** Registre des Porteurs connu de la plateforme (reconstruit depuis le topic « parc »). */
public interface RegistreParc {

    Collection<EcranParc> tous();

    Optional<EcranParc> trouver(String code);
}
