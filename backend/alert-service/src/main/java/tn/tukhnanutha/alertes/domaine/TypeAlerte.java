package tn.tukhnanutha.alertes.domaine;

/** Origine d'une alerte : une règle (seuil sur une mesure ou un statut), ou une prédiction de l'IA (BF8). */
public enum TypeAlerte {
    REGLE,
    /** Alerte préventive : l'IA prévoit une batterie bientôt faible ou un risque de panne élevé. */
    PREDICTION
}
