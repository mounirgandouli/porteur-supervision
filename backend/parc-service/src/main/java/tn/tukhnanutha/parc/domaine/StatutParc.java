package tn.tukhnanutha.parc.domaine;

/** Cycle de vie administratif d'un Porteur (distinct de son état technique calculé par la Télémétrie). */
public enum StatutParc {
    /** Enregistré, pas encore installé : n'a jamais envoyé de télémétrie. */
    PLANIFIE,
    /** A envoyé au moins une mesure. */
    EN_SERVICE,
    /** Intervention en cours : il peut continuer à émettre. */
    EN_MAINTENANCE,
    /** Archivé : la télémétrie qu'il enverrait est rejetée. */
    RETIRE
}
