package tn.tukhnanutha.simulateur.kafka;

import java.time.Instant;

/**
 * Message du topic « pannes » (clé = code du Porteur) : début ou fin d'une panne connue du simulateur. Le service IA
 * (BF8) s'en sert comme étiquettes pour l'entraînement supervisé (lu par ia/donnees.py côté ia-service).
 *
 * @param panne        BATTERIE, ECRAN, RESEAU, DEGRADATION_BATTERIE ou BATTERIE_FAIBLE (charge sous 20 %)
 * @param heureSimulee heure simulée (HH:mm) au moment du changement
 * @param batteriePct  charge à ce moment
 */
public record EvenementPanne(String porteurCode, String panne, Etat etat, Instant horodatage, String heureSimulee,
                             double batteriePct) {

    public enum Etat { DEBUT, FIN }
}
