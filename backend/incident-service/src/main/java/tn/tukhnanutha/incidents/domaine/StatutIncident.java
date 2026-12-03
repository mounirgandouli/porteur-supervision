package tn.tukhnanutha.incidents.domaine;

/** Cycle de vie : OUVERT -> ACQUITTE -> EN_INTERVENTION -> RESOLU -> CLOTURE. */
public enum StatutIncident {
    OUVERT,
    ACQUITTE,
    EN_INTERVENTION,
    RESOLU,
    CLOTURE;

    /** Un incident actif accueille les nouvelles alertes de son Porteur. */
    public boolean estActif() {
        return this == OUVERT || this == ACQUITTE || this == EN_INTERVENTION;
    }
}
