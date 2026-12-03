package tn.tukhnanutha.telemetrie.domaine;

public enum TypePorteur {
    /** Écran 360°, ronds-points et places. */
    A,
    /** Double écran, axes à fort trafic. */
    B,
    /** Écran simple, trottoirs. */
    C,
    /** Infrastructure, sans écran. */
    D;

    public boolean avecEcran() {
        return this != D;
    }
}
