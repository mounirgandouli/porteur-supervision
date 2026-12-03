package tn.tukhnanutha.alertes.kafka;

import java.time.Instant;
import java.util.List;

/**
 * Message du topic « statuts » publié par le service Télémétrie (même record là-bas).
 *
 * @param nouveauStatut EN_SERVICE, DEGRADE ou HORS_LIGNE
 */
public record ChangementStatut(
        String porteurCode,
        String ancienStatut,
        String nouveauStatut,
        List<String> raisons,
        Instant horodatage
) {
    public boolean estHorsLigne() {
        return "HORS_LIGNE".equals(nouveauStatut);
    }
}
