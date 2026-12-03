package tn.tukhnanutha.campagnes.domaine;

/** Types de Porteur (A écran 360°, B double écran, C écran simple, D sans écran). */
public enum TypePorteur {
    A(true), B(true), C(true), D(false);

    private final boolean avecEcran;

    TypePorteur(boolean avecEcran) {
        this.avecEcran = avecEcran;
    }

    public boolean avecEcran() {
        return avecEcran;
    }
}
