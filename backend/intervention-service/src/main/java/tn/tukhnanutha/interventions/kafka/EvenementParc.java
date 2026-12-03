package tn.tukhnanutha.interventions.kafka;

import tn.tukhnanutha.interventions.domaine.StatutParc;

import java.time.Instant;

/**
 * Message du topic « parc » publié par le service Parc. Seul le statut administratif est utile ici.
 *
 * @param type    AJOUT, MODIFICATION, MAINTENANCE_DEBUT, RETRAIT, SUPPRESSION…
 * @param porteur fiche après l'événement ; null pour SUPPRESSION et PREMIERE_CONNEXION
 */
public record EvenementParc(
        String type,
        String porteurCode,
        Instant horodatage,
        Fiche porteur
) {
    public record Fiche(String code, StatutParc statut) {
    }

    public boolean estUneSuppression() {
        return "SUPPRESSION".equals(type);
    }
}
