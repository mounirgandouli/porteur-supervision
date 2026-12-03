package tn.tukhnanutha.alertes.domaine;

/** Statut administratif publié par le service Parc (même énumération que là-bas). */
public enum StatutParc {
    PLANIFIE,
    EN_SERVICE,
    EN_MAINTENANCE,
    RETIRE;

    /** Pas d'alerte pour un Porteur en maintenance (intervention en cours) ou retiré. */
    public boolean autoriseLesAlertes() {
        return this != EN_MAINTENANCE && this != RETIRE;
    }
}
