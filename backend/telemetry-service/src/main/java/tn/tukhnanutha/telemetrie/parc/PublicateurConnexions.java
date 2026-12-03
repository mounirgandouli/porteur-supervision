package tn.tukhnanutha.telemetrie.parc;

/** Signale au service Parc le premier message d'un Porteur planifié. */
public interface PublicateurConnexions {

    /** Ne lève jamais d'exception : un échec est journalisé (le prochain message du Porteur le resignalera). */
    void publier(EvenementParc evenement);
}
