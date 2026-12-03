package tn.tukhnanutha.campagnes.domaine;

public enum SecteurAnnonceur {
    COMMERCE("Commerce"),
    RESTAURATION("Restauration"),
    BANQUE_ASSURANCE("Banque et assurance"),
    TELECOMS("Télécoms"),
    AUTOMOBILE("Automobile"),
    TOURISME("Tourisme"),
    INSTITUTIONNEL("Institutionnel"),
    AUTRE("Autre");

    private final String libelle;

    SecteurAnnonceur(String libelle) {
        this.libelle = libelle;
    }

    public String libelle() {
        return libelle;
    }
}
