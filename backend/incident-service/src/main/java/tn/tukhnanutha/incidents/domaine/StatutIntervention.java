package tn.tukhnanutha.incidents.domaine;

/** Statut d'une intervention, tel que publié par le service Interventions (sous-ensemble). */
public enum StatutIntervention {
    PLANIFIEE,
    EN_COURS,
    TERMINEE,
    ANNULEE;

    /** Une intervention ouverte est encore à faire ou en cours. */
    public boolean estOuverte() {
        return this == PLANIFIEE || this == EN_COURS;
    }
}
