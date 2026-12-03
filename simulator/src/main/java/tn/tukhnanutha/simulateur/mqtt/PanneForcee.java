package tn.tukhnanutha.simulateur.mqtt;

import tn.tukhnanutha.simulateur.modele.Panne;

/**
 * Ce qu'une démonstration peut forcer par « simulateur/pannes » (même énumération que PanneSimulee côté Télémétrie) :
 * une panne (AUCUNE = réparer), une dégradation lente de la batterie (BF8), ou l'échec de la prochaine commande à distance.
 */
public enum PanneForcee {
    AUCUNE,
    BATTERIE,
    ECRAN,
    RESEAU,
    CAPTEURS_METEO,
    /** La prochaine commande reçue par ce Porteur échoue (pour montrer le statut ECHOUEE en démonstration). */
    ECHEC_COMMANDE,
    /**
     * Dégradation lente de la batterie (BF8) : la charge baisse progressivement jusqu'à la batterie faible, pour montrer
     * l'alerte préventive de l'IA avant l'alerte « Batterie faible ». Dure jusqu'à une intervention (ou AUCUNE).
     */
    DEGRADATION_BATTERIE;

    /** @return la panne correspondante, ou null pour ECHEC_COMMANDE et DEGRADATION_BATTERIE */
    public Panne enPanne() {
        return this == ECHEC_COMMANDE || this == DEGRADATION_BATTERIE ? null : Panne.valueOf(name());
    }
}
