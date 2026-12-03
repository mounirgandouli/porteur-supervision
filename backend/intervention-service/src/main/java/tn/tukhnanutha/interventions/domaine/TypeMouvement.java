package tn.tukhnanutha.interventions.domaine;

/** Nature d'un mouvement de stock. */
public enum TypeMouvement {
    /** Entrée : réapprovisionnement par un administrateur ou un opérateur. */
    REAPPROVISIONNEMENT,
    /** Sortie : pièces déclarées par le technicien en terminant une intervention. */
    SORTIE_INTERVENTION
}
