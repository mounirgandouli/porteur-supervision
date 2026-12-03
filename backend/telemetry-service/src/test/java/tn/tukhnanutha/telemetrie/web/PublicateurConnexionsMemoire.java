package tn.tukhnanutha.telemetrie.web;

import tn.tukhnanutha.telemetrie.parc.EvenementParc;
import tn.tukhnanutha.telemetrie.parc.PublicateurConnexions;

import java.util.ArrayList;
import java.util.List;

/** Remplace Kafka dans les tests : garde les PREMIERE_CONNEXION publiées. */
class PublicateurConnexionsMemoire implements PublicateurConnexions {

    private final List<EvenementParc> publies = new ArrayList<>();

    @Override
    public synchronized void publier(EvenementParc evenement) {
        publies.add(evenement);
    }

    synchronized List<String> codes() {
        return publies.stream().map(EvenementParc::porteurCode).toList();
    }

    synchronized void vider() {
        publies.clear();
    }
}
