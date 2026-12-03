package tn.tukhnanutha.parc.evenement;

import java.time.Instant;

/**
 * Message publié sur le topic Kafka « parc » (clé = code du Porteur).
 * Même contrat que le record EvenementParc du service Télémétrie.
 *
 * @param source  service émetteur (parc-service ou telemetry-service)
 * @param motif   motif saisi (déplacement, maintenance, retrait), sinon null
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
    public static final String SOURCE = "parc-service";
}
