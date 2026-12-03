package tn.tukhnanutha.parc.evenement;

/** Événements publiés sur le topic Kafka « parc ». */
public enum TypeEvenementParc {
    AJOUT,
    MODIFICATION,
    DEPLACEMENT,
    MAINTENANCE_DEBUT,
    MAINTENANCE_FIN,
    RETRAIT,
    /** Suppression définitive d'un Porteur planifié jamais connecté (erreur de saisie). */
    SUPPRESSION,
    /** Confirmation par le service Parc du passage PLANIFIE -> EN_SERVICE. */
    MISE_EN_SERVICE,
    /** Émis par le service Télémétrie au premier message d'un Porteur planifié ; sans fiche. */
    PREMIERE_CONNEXION
}
