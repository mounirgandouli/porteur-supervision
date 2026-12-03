package tn.tukhnanutha.campagnes.depot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import tn.tukhnanutha.campagnes.domaine.Annonceur;
import tn.tukhnanutha.campagnes.domaine.SecteurAnnonceur;

/** Entité JPA interne (jamais exposée) ; les règles sont dans {@link Annonceur}. */
@Entity
@Table(name = "annonceur")
public class AnnonceurEntite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String nom;
    @Column(name = "contact_nom")
    private String contactNom;
    @Column(name = "contact_courriel")
    private String contactCourriel;
    @Column(name = "contact_telephone")
    private String contactTelephone;
    @Enumerated(EnumType.STRING)
    private SecteurAnnonceur secteur;
    private boolean actif;

    protected AnnonceurEntite() {
    }

    public static AnnonceurEntite depuis(Annonceur a) {
        AnnonceurEntite e = new AnnonceurEntite();
        e.id = a.id();
        e.copier(a);
        return e;
    }

    public void copier(Annonceur a) {
        nom = a.nom();
        contactNom = a.contactNom();
        contactCourriel = a.contactCourriel();
        contactTelephone = a.contactTelephone();
        secteur = a.secteur();
        actif = a.actif();
    }

    public Annonceur versDomaine() {
        return new Annonceur(id, nom, contactNom, contactCourriel, contactTelephone, secteur, actif);
    }

    public Long getId() {
        return id;
    }
}
