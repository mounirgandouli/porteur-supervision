package tn.tukhnanutha.telemetrie.domaine;

/** Sévérité d'une alerte, telle que publiée par le service Alertes (même énumération que là-bas). */
public enum Severite {
    MINEURE,
    MAJEURE,
    CRITIQUE;

    /** À partir de MAJEURE, une alerte rend le Porteur DEGRADE. */
    public boolean degrade() {
        return this != MINEURE;
    }
}
