package tn.tukhnanutha.alertes.web;

import tn.tukhnanutha.alertes.dto.EvenementAlerte;
import tn.tukhnanutha.alertes.kafka.PublicateurAlertes;

import java.util.ArrayList;
import java.util.List;

/** Remplace Kafka dans les tests : garde les événements publiés sur le topic « alertes ». */
class PublicateurAlertesMemoire implements PublicateurAlertes {

    private final List<EvenementAlerte> publies = new ArrayList<>();

    @Override
    public synchronized void publier(EvenementAlerte evenement) {
        publies.add(evenement);
    }

    synchronized List<EvenementAlerte> publies() {
        return List.copyOf(publies);
    }

    synchronized List<EvenementAlerte.Type> types() {
        return publies.stream().map(EvenementAlerte::type).toList();
    }

    synchronized void vider() {
        publies.clear();
    }
}
