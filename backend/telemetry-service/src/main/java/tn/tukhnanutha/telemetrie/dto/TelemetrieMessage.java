package tn.tukhnanutha.telemetrie.dto;

import java.time.Instant;
import java.util.Set;

/**
 * Message reçu sur porteurs/{code}/telemetry.
 * Même contrat que le record Telemetrie du simulateur.
 */
public record TelemetrieMessage(
        String porteurCode,
        String type,
        String ville,
        double latitude,
        double longitude,
        Instant horodatage,
        /** Heure de la journée simulée, au format HH:mm ; absente pour un vrai Porteur. */
        String heureSimulee,
        double batteriePct,
        double productionSolaireW,
        double productionEolienneW,
        double consommationW,
        int utilisateursWifi,
        double debitMbps,
        boolean ecranActif,
        double temperatureC,
        double humiditePct,
        double ventKmh,
        /** Mode économie activé par une commande à distance (écran à 40 %, consommation réduite). */
        boolean modeEconomie,
        /** Contenu affiché par l'écran (commande CHANGER_CONTENU_ECRAN) ; null pour un type D. */
        String contenuEcran,
        /** État simulé explicite ; null pour les Porteurs qui n'envoient pas ce champ. */
        Set<String> pannesSimulees
) {
    /** Compatibilité avec les messages de test et les émetteurs antérieurs au champ pannesSimulees. */
    public TelemetrieMessage(String porteurCode, String type, String ville, double latitude, double longitude,
                             Instant horodatage, String heureSimulee, double batteriePct, double productionSolaireW,
                             double productionEolienneW, double consommationW, int utilisateursWifi, double debitMbps,
                             boolean ecranActif, double temperatureC, double humiditePct, double ventKmh,
                             boolean modeEconomie, String contenuEcran) {
        this(porteurCode, type, ville, latitude, longitude, horodatage, heureSimulee, batteriePct,
                productionSolaireW, productionEolienneW, consommationW, utilisateursWifi, debitMbps,
                ecranActif, temperatureC, humiditePct, ventKmh, modeEconomie, contenuEcran, null);
    }
}
