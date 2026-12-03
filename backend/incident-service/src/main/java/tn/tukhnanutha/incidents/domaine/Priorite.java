package tn.tukhnanutha.incidents.domaine;

/** Priorité d'un incident, de la moins urgente à la plus urgente (l'ordre des constantes sert à comparer). */
public enum Priorite {
    BASSE,
    MOYENNE,
    HAUTE,
    CRITIQUE;

    /** Priorité d'une alerte de règle : CRITIQUE -> Critique, MAJEURE -> Haute, MINEURE -> Moyenne. */
    public static Priorite depuis(Severite severite) {
        return switch (severite) {
            case CRITIQUE -> CRITIQUE;
            case MAJEURE -> HAUTE;
            case MINEURE -> MOYENNE;
        };
    }
}
