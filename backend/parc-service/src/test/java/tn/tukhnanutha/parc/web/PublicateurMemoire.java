package tn.tukhnanutha.parc.web;

import tn.tukhnanutha.parc.evenement.EvenementParc;
import tn.tukhnanutha.parc.evenement.PublicateurEvenements;
import tn.tukhnanutha.parc.evenement.TypeEvenementParc;

import java.util.ArrayList;
import java.util.List;

/** Remplace Kafka dans les tests : garde les événements publiés pour les vérifier. */
class PublicateurMemoire implements PublicateurEvenements {

    private final List<EvenementParc> publies = new ArrayList<>();

    @Override
    public synchronized void publier(EvenementParc evenement) {
        publies.add(evenement);
    }

    synchronized List<TypeEvenementParc> types() {
        return publies.stream().map(EvenementParc::type).toList();
    }

    synchronized EvenementParc dernier() {
        return publies.get(publies.size() - 1);
    }

    synchronized void vider() {
        publies.clear();
    }
}
