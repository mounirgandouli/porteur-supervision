package tn.tukhnanutha.alertes.domaine;

/** Comparaison entre la valeur observée et le seuil d'une règle : la règle se déclenche quand elle est vraie. */
public enum Operateur {
    INFERIEUR("<"),
    INFERIEUR_OU_EGAL("≤"),
    SUPERIEUR(">"),
    SUPERIEUR_OU_EGAL("≥"),
    EGAL("="),
    DIFFERENT("≠");

    private static final double TOLERANCE = 1e-9;

    private final String symbole;

    Operateur(String symbole) {
        this.symbole = symbole;
    }

    public String symbole() {
        return symbole;
    }

    public boolean estVerifie(double valeur, double seuil) {
        return switch (this) {
            case INFERIEUR -> valeur < seuil;
            case INFERIEUR_OU_EGAL -> valeur <= seuil;
            case SUPERIEUR -> valeur > seuil;
            case SUPERIEUR_OU_EGAL -> valeur >= seuil;
            case EGAL -> Math.abs(valeur - seuil) < TOLERANCE;
            case DIFFERENT -> Math.abs(valeur - seuil) >= TOLERANCE;
        };
    }
}
