package tn.tukhnanutha.utilisateurs.annuaire;

/** Jeton d'accès du compte de service pour l'API d'administration de Keycloak. */
public interface FournisseurJeton {

    String jeton();

    /** Oublie le jeton courant (ex. après un 401) : le prochain appel en redemande un. */
    void invalider();
}
