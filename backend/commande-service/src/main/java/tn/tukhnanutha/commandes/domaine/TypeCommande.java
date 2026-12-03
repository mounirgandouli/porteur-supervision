package tn.tukhnanutha.commandes.domaine;

/** Commandes à distance (BF6) et leurs paramètres. */
public enum TypeCommande {
    /** Paramètre « coeur » : ECRAN, ROUTEUR ou CAPTEURS. */
    REDEMARRER_COEUR,
    /** Paramètre « actif » (booléen) : écran à 40 % de luminosité, consommation réduite. */
    MODE_ECONOMIE,
    /** Paramètre « contenuId » : identifiant du contenu à afficher. Sans objet pour un type D (pas d'écran). */
    CHANGER_CONTENU_ECRAN
}
