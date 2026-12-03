package tn.tukhnanutha.telemetrie.demo;

/**
 * Message publié sur le topic MQTT « simulateur/pannes ».
 * Même contrat que le record CommandePanne du simulateur.
 *
 * @param dureeTicks nombre d'envois du simulateur (5 s réelles chacun)
 */
public record CommandePanne(String porteurCode, PanneSimulee panne, int dureeTicks, SeveritePanne severite) {
    public CommandePanne(String porteurCode, PanneSimulee panne, int dureeTicks) {
        this(porteurCode, panne, dureeTicks, SeveritePanne.CRITIQUE);
    }
}
