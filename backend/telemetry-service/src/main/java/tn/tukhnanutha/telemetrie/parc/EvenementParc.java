package tn.tukhnanutha.telemetrie.parc;

import java.time.Instant;

/**
 * Message du topic Kafka « parc ».
 * Même contrat que le record EvenementParc du service Parc.
 *
 * @param porteur fiche après l'événement ; null pour SUPPRESSION et PREMIERE_CONNEXION
 */
public record EvenementParc(
        TypeEvenementParc type,
        String porteurCode,
        Instant horodatage,
        String source,
        String motif,
        FichePorteur porteur
) {
    public static final String SOURCE = "telemetry-service";

    public static EvenementParc premiereConnexion(String code, Instant recueA) {
        return new EvenementParc(TypeEvenementParc.PREMIERE_CONNEXION, code, recueA, SOURCE, null, null);
    }
}
