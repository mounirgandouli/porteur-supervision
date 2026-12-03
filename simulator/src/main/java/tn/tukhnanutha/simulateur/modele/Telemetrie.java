package tn.tukhnanutha.simulateur.modele;

import java.time.Instant;
import java.util.Set;

/**
 * Message de télémétrie publié par un Porteur sur le topic
 * porteurs/{code}/telemetry. C'est le contrat partagé avec le service Télémétrie.
 */
public record Telemetrie(
        String porteurCode,
        String type,
        String ville,
        double latitude,
        double longitude,
        Instant horodatage,
        /** Heure de la journée simulée, au format HH:mm (cycle jour/nuit du simulateur). */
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
        /** Pannes simulées actives au moment de la mesure, pour le badge de supervision. */
        Set<String> pannesSimulees
) {
    /** Compatibilité des producteurs de télémétrie de test utilisant le contrat précédent. */
    public Telemetrie(String porteurCode, String type, String ville, double latitude, double longitude,
                      Instant horodatage, String heureSimulee, double batteriePct, double productionSolaireW,
                      double productionEolienneW, double consommationW, int utilisateursWifi, double debitMbps,
                      boolean ecranActif, double temperatureC, double humiditePct, double ventKmh,
                      boolean modeEconomie, String contenuEcran) {
        this(porteurCode, type, ville, latitude, longitude, horodatage, heureSimulee, batteriePct,
                productionSolaireW, productionEolienneW, consommationW, utilisateursWifi, debitMbps,
                ecranActif, temperatureC, humiditePct, ventKmh, modeEconomie, contenuEcran, Set.of());
    }
}
