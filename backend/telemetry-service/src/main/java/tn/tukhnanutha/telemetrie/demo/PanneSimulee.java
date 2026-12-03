package tn.tukhnanutha.telemetrie.demo;

/**
 * Ce que le simulateur sait forcer (même énumération que PanneForcee côté simulateur). AUCUNE = réparer ;
 * ECHEC_COMMANDE = la prochaine commande à distance du Porteur échoue (démonstration du statut ECHOUEE).
 * Les pannes sont cumulables et expirent selon dureeTicks ; AUCUNE restaure tout l'état simulé. DEGRADATION_BATTERIE
 * fait baisser la charge progressivement, pour illustrer l'aide préventive BF8.
 */
public enum PanneSimulee {
    BATTERIE,
    ECRAN,
    RESEAU,
    CAPTEURS_METEO,
    AUCUNE,
    ECHEC_COMMANDE,
    DEGRADATION_BATTERIE
}
