package tn.tukhnanutha.incidents.domaine;

/** Ce qu'il faut faire d'une alerte reçue pour un Porteur. */
public enum DecisionRegroupement {
    /** Ouvrir un nouvel incident. */
    CREER,
    /** L'ajouter (ou mettre à jour son état) dans l'incident existant. */
    RATTACHER,
    /** L'ajouter à l'incident résolu, qui est rouvert. */
    ROUVRIR,
    /** Rien à faire (alerte déjà terminée, sans incident pour l'accueillir). */
    IGNORER
}
