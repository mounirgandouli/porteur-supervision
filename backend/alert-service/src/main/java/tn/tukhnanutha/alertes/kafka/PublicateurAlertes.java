package tn.tukhnanutha.alertes.kafka;

import tn.tukhnanutha.alertes.dto.EvenementAlerte;

/**
 * Publie chaque création et chaque changement d'alerte (topic « alertes ») : le service Télémétrie
 * en déduit le statut DEGRADE des Porteurs, d'autres services pourront s'y abonner (notifications, IA…).
 */
public interface PublicateurAlertes {

    /** Ne lève jamais d'exception : un échec est journalisé. */
    void publier(EvenementAlerte evenement);
}
