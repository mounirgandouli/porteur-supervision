package tn.tukhnanutha.telemetrie.diffusion;

import tn.tukhnanutha.telemetrie.domaine.Mesure;
import tn.tukhnanutha.telemetrie.domaine.Porteur;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;

import java.time.Instant;

/**
 * Mesure acceptée, publiée sur le topic Kafka « mesures » (clé = code du Porteur).
 * Même contrat que le record MesureRecue du service Alertes.
 *
 * @param type   type du Porteur selon le registre du parc (D = sans écran)
 * @param ville  ville du Porteur selon le registre du parc (rapports par ville, BF10)
 * @param latitude,longitude position selon le registre du parc (cartes des espaces filiales)
 * @param modeEconomie,contenuEcran réglages pilotés par les commandes à distance (espace « Mes écrans »)
 * @param recueA instant de réception par la Télémétrie
 * @param statutParc statut administratif du registre (EN_SERVICE, EN_MAINTENANCE…), pour les services qui ne l'ont pas
 *                   (le topic « statuts » ne porte que le statut technique)
 */
public record MesureDiffusee(
        String porteurCode,
        TypePorteur type,
        String ville,
        double latitude,
        double longitude,
        Instant horodatage,
        Instant recueA,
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
        boolean modeEconomie,
        String contenuEcran,
        String statutParc
) {
    /** @param p Porteur après application de la mesure (type, ville, position et réglages à jour) */
    public static MesureDiffusee depuis(Mesure m, Porteur p, String heureSimulee, Instant recueA) {
        return new MesureDiffusee(m.getPorteurCode(), p.getType(), p.getVille(), p.getLatitude(), p.getLongitude(),
                m.getHorodatage(), recueA, heureSimulee,
                m.getBatteriePct(), m.getProductionSolaireW(), m.getProductionEolienneW(), m.getConsommationW(),
                m.getUtilisateursWifi(), m.getDebitMbps(), m.isEcranActif(), m.getTemperatureC(),
                m.getHumiditePct(), m.getVentKmh(), p.isModeEconomie(), p.getContenuEcran(),
                p.getStatutParc() == null ? null : p.getStatutParc().name());
    }
}
