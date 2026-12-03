package tn.tukhnanutha.alertes.kafka;

import java.time.Instant;

/**
 * Message du topic « mesures » publié par le service Télémétrie (record MesureDiffusee là-bas).
 * Seuls les champs utiles aux règles sont lus ; les autres sont ignorés.
 *
 * @param type A, B, C ou D (D = sans écran)
 */
public record MesureRecue(
        String porteurCode,
        String type,
        Instant horodatage,
        Instant recueA,
        double batteriePct,
        double consommationW,
        int utilisateursWifi,
        double debitMbps,
        boolean ecranActif,
        double temperatureC
) {
    public boolean avecEcran() {
        return type != null && !"D".equals(type);
    }
}
