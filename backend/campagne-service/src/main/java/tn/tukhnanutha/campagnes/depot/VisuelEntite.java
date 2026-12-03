package tn.tukhnanutha.campagnes.depot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Métadonnées d'un visuel ; le fichier lui-même est dans le volume (nom de stockage aléatoire). */
@Entity
@Table(name = "visuel")
public class VisuelEntite {

    @Id
    @Column(name = "campagne_id")
    private Long campagneId;
    @Column(name = "nom_stockage")
    private String nomStockage;
    @Column(name = "nom_origine")
    private String nomOrigine;
    @Column(name = "type_mime")
    private String typeMime;
    private int largeur;
    private int hauteur;
    private long taille;
    private String sha256;
    @Column(name = "televerse_le")
    private Instant televerseLe;

    protected VisuelEntite() {
    }

    public VisuelEntite(Long campagneId, String nomStockage, String nomOrigine, String typeMime, int largeur,
                        int hauteur, long taille, String sha256, Instant televerseLe) {
        this.campagneId = campagneId;
        this.nomStockage = nomStockage;
        this.nomOrigine = nomOrigine;
        this.typeMime = typeMime;
        this.largeur = largeur;
        this.hauteur = hauteur;
        this.taille = taille;
        this.sha256 = sha256;
        this.televerseLe = televerseLe;
    }

    public Long getCampagneId() { return campagneId; }
    public String getNomStockage() { return nomStockage; }
    public String getNomOrigine() { return nomOrigine; }
    public String getTypeMime() { return typeMime; }
    public int getLargeur() { return largeur; }
    public int getHauteur() { return hauteur; }
    public long getTaille() { return taille; }
    public String getSha256() { return sha256; }
    public Instant getTeleverseLe() { return televerseLe; }
}
