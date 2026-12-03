package tn.tukhnanutha.campagnes.domaine;

/** Pourquoi un écran ciblé ne diffuse pas pendant un créneau. */
public enum CauseInterruption {
    HORS_LIGNE("Porteur hors ligne", false),
    ECRAN_ETEINT("Écran éteint", true),
    PANNE("Panne d'écran", true),
    MAINTENANCE("Maintenance ou Porteur hors service", false),
    CONTENU_NON_AFFICHE("Contenu de la campagne pas (ou plus) affiché", false);

    private final String libelle;
    private final boolean declencheIncident;

    CauseInterruption(String libelle, boolean declencheIncident) {
        this.libelle = libelle;
        this.declencheIncident = declencheIncident;
    }

    public String libelle() {
        return libelle;
    }

    /** Écran éteint ou en panne pendant une campagne en cours : relève l'incident du Porteur (BF11). */
    public boolean declencheIncident() {
        return declencheIncident;
    }
}
