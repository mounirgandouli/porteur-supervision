package tn.tukhnanutha.incidents.domaine;

/** Cycle de vie d'une alerte, tel que publié par le service Alertes. */
public enum StatutAlerte {
    OUVERTE,
    ACQUITTEE,
    RESOLUE,
    CLOTUREE;

    public boolean estActive() {
        return this == OUVERTE || this == ACQUITTEE;
    }
}
