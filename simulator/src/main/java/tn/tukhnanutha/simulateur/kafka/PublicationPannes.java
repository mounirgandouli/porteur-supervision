package tn.tukhnanutha.simulateur.kafka;

/** Publie les débuts et fins de pannes (topic « pannes », BF8). */
public interface PublicationPannes {

    /** Sans Kafka (tests) : rien n'est publié. */
    PublicationPannes AUCUNE = evenement -> {
    };

    void publier(EvenementPanne evenement);
}
