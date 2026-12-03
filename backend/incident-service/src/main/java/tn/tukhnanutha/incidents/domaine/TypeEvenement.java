package tn.tukhnanutha.incidents.domaine;

/** Nature d'une ligne de la chronologie d'un incident. */
public enum TypeEvenement {
    OUVERTURE,
    ALERTE_RATTACHEE,
    ALERTE_RESOLUE,
    ALERTE_REMPLACEE,
    PRIORITE_RELEVEE,
    ACQUITTEMENT,
    INTERVENTION,
    RESOLUTION_PROPOSEE,
    RESOLUTION,
    REOUVERTURE,
    CLOTURE,
    COMMENTAIRE,
    ESCALADE
}
