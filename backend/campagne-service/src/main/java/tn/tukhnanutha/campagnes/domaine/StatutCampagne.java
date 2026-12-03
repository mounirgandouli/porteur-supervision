package tn.tukhnanutha.campagnes.domaine;

public enum StatutCampagne {
    BROUILLON("Brouillon"), PLANIFIEE("Planifiée"), EN_COURS("En cours"), TERMINEE("Terminée"), SUSPENDUE("Suspendue");

    private final String libelle;

    StatutCampagne(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }

    /** Une campagne planifiée ou en cours occupe ses écrans (les autres statuts les laissent libres). */
    public boolean occupeLesEcrans() {
        return this == PLANIFIEE || this == EN_COURS;
    }
}
