package tn.tukhnanutha.rapports.domaine;

/** Espaces dédiés des responsables de filiale : leur page d'accueil, vue sous l'angle de leur métier. */
public enum Espace {
    ECRANS("Mes écrans"),
    RESEAU("Mon réseau"),
    ENERGIE("Mon énergie"),
    METEO("Ma météo"),
    DONNEES("Mes données"),
    OPERATIONS("Mes opérations");

    private final String titre;

    Espace(String titre) {
        this.titre = titre;
    }

    public String titre() {
        return titre;
    }
}
