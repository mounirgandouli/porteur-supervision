package tn.tukhnanutha.telemetrie.diffusion;

import tn.tukhnanutha.telemetrie.domaine.StatutPorteur;

import java.time.Instant;
import java.util.List;

/**
 * Changement de statut technique d'un Porteur (dont le passage HORS_LIGNE), publié sur le topic « statuts ».
 * Même contrat que le record ChangementStatut du service Alertes.
 */
public record ChangementStatut(
        String porteurCode,
        StatutPorteur ancienStatut,
        StatutPorteur nouveauStatut,
        List<String> raisons,
        Instant horodatage
) {
}
