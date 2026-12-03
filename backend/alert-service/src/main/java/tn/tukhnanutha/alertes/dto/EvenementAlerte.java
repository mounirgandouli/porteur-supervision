package tn.tukhnanutha.alertes.dto;

/**
 * Message diffusé sur le WebSocket (/topic/alertes) après chaque création ou changement d'une alerte.
 *
 * @param type NOUVELLE à l'ouverture, MISE_A_JOUR ensuite (acquittement, résolution, clôture, sévérité)
 */
public record EvenementAlerte(Type type, AlerteDto alerte) {

    public enum Type { NOUVELLE, MISE_A_JOUR }

    public static EvenementAlerte nouvelle(AlerteDto alerte) {
        return new EvenementAlerte(Type.NOUVELLE, alerte);
    }

    public static EvenementAlerte miseAJour(AlerteDto alerte) {
        return new EvenementAlerte(Type.MISE_A_JOUR, alerte);
    }
}
