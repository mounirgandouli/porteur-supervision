package tn.tukhnanutha.alertes.domaine;

import java.util.EnumSet;
import java.util.Set;

/** Cycle de vie : OUVERTE -> ACQUITTEE -> RESOLUE -> CLOTUREE (une alerte OUVERTE peut aussi être résolue directement). */
public enum StatutAlerte {
    /** Problème détecté, personne ne l'a encore pris en charge. */
    OUVERTE,
    /** Un opérateur l'a vue et la prend en charge ; le problème est toujours là. */
    ACQUITTEE,
    /** Le problème a disparu (retour dans les seuils, maintenance) ou un opérateur l'a déclaré résolu. */
    RESOLUE,
    /** Archivée. */
    CLOTUREE;

    /** Statuts où l'alerte est encore active : une seule alerte active par Porteur et par règle. */
    public static final Set<StatutAlerte> ACTIFS = EnumSet.of(OUVERTE, ACQUITTEE);

    public boolean estActif() {
        return ACTIFS.contains(this);
    }
}
