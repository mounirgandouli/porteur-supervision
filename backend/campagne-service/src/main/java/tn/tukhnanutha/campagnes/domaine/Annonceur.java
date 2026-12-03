package tn.tukhnanutha.campagnes.domaine;

import java.util.regex.Pattern;

/** Annonceur : nom, contact (au moins un e-mail ou un téléphone), secteur. Règles sans Spring. */
public class Annonceur {

    private static final Pattern COURRIEL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern TELEPHONE = Pattern.compile("^[+0-9][0-9 .()-]{5,24}$");

    private Long id;
    private String nom;
    private String contactNom;
    private String contactCourriel;
    private String contactTelephone;
    private SecteurAnnonceur secteur;
    private boolean actif = true;

    public Annonceur(String nom, String contactNom, String contactCourriel, String contactTelephone,
                     SecteurAnnonceur secteur) {
        renseigner(nom, contactNom, contactCourriel, contactTelephone, secteur);
    }

    /** Reconstitution depuis la persistance. */
    public Annonceur(Long id, String nom, String contactNom, String contactCourriel, String contactTelephone,
                     SecteurAnnonceur secteur, boolean actif) {
        this(nom, contactNom, contactCourriel, contactTelephone, secteur);
        this.id = id;
        this.actif = actif;
    }

    public final void renseigner(String nom, String contactNom, String contactCourriel, String contactTelephone,
                                 SecteurAnnonceur secteur) {
        String n = nom == null ? "" : nom.trim();
        if (n.length() < 2 || n.length() > 120) {
            throw new DonneesInvalidesException("Le nom de l'annonceur compte de 2 à 120 caractères");
        }
        String cn = contactNom == null ? "" : contactNom.trim();
        if (cn.isEmpty() || cn.length() > 120) {
            throw new DonneesInvalidesException("Le nom du contact est obligatoire (120 caractères au plus)");
        }
        String mel = contactCourriel == null || contactCourriel.isBlank() ? null : contactCourriel.trim();
        String tel = contactTelephone == null || contactTelephone.isBlank() ? null : contactTelephone.trim();
        if (mel == null && tel == null) {
            throw new DonneesInvalidesException("Renseignez au moins l'e-mail ou le téléphone du contact");
        }
        if (mel != null && !COURRIEL.matcher(mel).matches()) {
            throw new DonneesInvalidesException("L'adresse e-mail du contact n'est pas valide");
        }
        if (tel != null && !TELEPHONE.matcher(tel).matches()) {
            throw new DonneesInvalidesException("Le numéro de téléphone du contact n'est pas valide");
        }
        if (secteur == null) {
            throw new DonneesInvalidesException("Le secteur d'activité est obligatoire");
        }
        this.nom = n;
        this.contactNom = cn;
        this.contactCourriel = mel;
        this.contactTelephone = tel;
        this.secteur = secteur;
    }

    public void desactiver() {
        actif = false;
    }

    public void reactiver() {
        actif = true;
    }

    public Long id() { return id; }
    public String nom() { return nom; }
    public String contactNom() { return contactNom; }
    public String contactCourriel() { return contactCourriel; }
    public String contactTelephone() { return contactTelephone; }
    public SecteurAnnonceur secteur() { return secteur; }
    public boolean actif() { return actif; }
}
