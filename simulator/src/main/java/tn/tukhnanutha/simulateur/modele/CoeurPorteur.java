package tn.tukhnanutha.simulateur.modele;

/** Sous-systèmes d'un Porteur que la commande REDEMARRER_COEUR peut redémarrer. */
public enum CoeurPorteur {
    /** Écran publicitaire : un redémarrage répare une panne d'écran. */
    ECRAN,
    /** Routeur Wi-Fi : les sessions des utilisateurs sont coupées. */
    ROUTEUR,
    /** Capteurs (météo, énergie) : sans effet visible dans la simulation. */
    CAPTEURS
}
