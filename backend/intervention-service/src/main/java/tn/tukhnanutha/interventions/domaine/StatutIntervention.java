package tn.tukhnanutha.interventions.domaine;

/** PLANIFIEE → EN_COURS → TERMINEE ; ANNULEE depuis PLANIFIEE ou EN_COURS. */
public enum StatutIntervention {
    PLANIFIEE,
    EN_COURS,
    TERMINEE,
    ANNULEE;

    public boolean estOuverte() {
        return this == PLANIFIEE || this == EN_COURS;
    }
}
