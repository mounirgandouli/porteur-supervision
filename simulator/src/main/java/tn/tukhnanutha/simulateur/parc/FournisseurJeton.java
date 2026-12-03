package tn.tukhnanutha.simulateur.parc;

/** Jeton d'accès pour appeler les services protégés (BF1). */
public interface FournisseurJeton {

    /** Jeton valide, obtenu ou renouvelé au besoin. */
    String jeton();

    /** Oublie le jeton courant (ex. après un 401) : le prochain appel en redemande un. */
    void invalider();
}
