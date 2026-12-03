package tn.tukhnanutha.incidents.domaine;

/** Paliers de notification : rappel aux opérateurs, puis escalade au responsable TPOT, puis à la Direction. */
public enum NiveauEscalade {
    /** 2/3 du délai d'acquittement écoulés, incident toujours OUVERT : opérateurs. */
    RAPPEL,
    /** Délai d'acquittement dépassé : responsable de la filiale TPOT. */
    ESCALADE_1,
    /** Délai de résolution dépassé : Direction. */
    ESCALADE_2
}
