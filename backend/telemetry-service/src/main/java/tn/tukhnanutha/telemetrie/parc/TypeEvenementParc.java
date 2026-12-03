package tn.tukhnanutha.telemetrie.parc;

/** Même énumération que dans le service Parc. */
public enum TypeEvenementParc {
    AJOUT,
    MODIFICATION,
    DEPLACEMENT,
    MAINTENANCE_DEBUT,
    MAINTENANCE_FIN,
    RETRAIT,
    SUPPRESSION,
    MISE_EN_SERVICE,
    /** Émis par ce service au premier message d'un Porteur planifié. */
    PREMIERE_CONNEXION
}
