package tn.tukhnanutha.commandes.kafka;

import tn.tukhnanutha.commandes.dto.CommandeDto;

/** Publication des changements de statut sur le topic « commandes ». */
public interface PublicateurCommandes {

    /** Ne lève pas d'exception : une panne de Kafka ne doit pas bloquer le cycle de vie des commandes. */
    void publier(CommandeDto commande);
}
