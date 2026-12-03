package tn.tukhnanutha.campagnes.domaine;

import java.time.Instant;

/**
 * Dernier état connu d'un écran, d'après le registre, les mesures, les statuts et les alertes.
 *
 * @param statutParc          statut administratif (PLANIFIE, EN_SERVICE, EN_MAINTENANCE, RETIRE)
 * @param horsLigne           statut technique HORS_LIGNE (topic « statuts »)
 * @param derniereMesure      instant (réel) de la dernière mesure, null si aucune
 * @param ecranActif          valeur de la dernière mesure, null si inconnue
 * @param contenuEcran        contenu affiché d'après la dernière mesure
 * @param alerteEcranActive   une alerte ECRAN_ACTIF ou une panne d'écran est active
 * @param utilisateursWifi    utilisateurs Wi-Fi de la dernière mesure
 */
public record EtatEcran(String statutParc, boolean horsLigne, Instant derniereMesure, Boolean ecranActif,
                        String contenuEcran, boolean alerteEcranActive, int utilisateursWifi) {

    public static EtatEcran inconnu(String statutParc) {
        return new EtatEcran(statutParc, false, null, null, null, false, 0);
    }
}
