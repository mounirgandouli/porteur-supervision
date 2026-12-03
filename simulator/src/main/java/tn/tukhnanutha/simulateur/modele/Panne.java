package tn.tukhnanutha.simulateur.modele;

/** Pannes que le simulateur peut injecter pour tester la supervision. */
public enum Panne {
    AUCUNE,
    /**
     * Cellule défectueuse : la batterie ne stocke plus ce que produisent les panneaux et fuit (consommation × 2).
     * Sans ce blocage de la recharge, le plein soleil effacerait la panne en un seul envoi à l'accélération x288.
     */
    BATTERIE,
    /** L'écran publicitaire s'éteint. */
    ECRAN,
    /** Selon la sévérité, le débit baisse ou le Porteur devient injoignable. */
    RESEAU,
    /** Les mesures météo simulées deviennent anormales jusqu'à restauration/expiration. */
    CAPTEURS_METEO
}
