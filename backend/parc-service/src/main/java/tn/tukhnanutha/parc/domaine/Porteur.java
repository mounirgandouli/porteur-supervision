package tn.tukhnanutha.parc.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Fiche d'un Porteur dans le registre du parc. Les règles du cycle de vie sont ici,
 * sans dépendance à Spring, pour être testées unitairement.
 * <p>
 * La position ne change que par {@link #deplacer}, afin de toujours garder l'historique.
 */
@Entity
@Table(name = "porteur")
public class Porteur {

    @Id
    @Column(length = 32)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(length = 4, nullable = false)
    private TypePorteur type;

    @Column(nullable = false)
    private String ville;
    private double latitude;
    private double longitude;

    @Enumerated(EnumType.STRING)
    @Column(length = 16, nullable = false)
    private StatutParc statut;

    private LocalDate dateMiseEnServicePrevue;
    /** Premier message reçu par la Télémétrie ; null tant que le Porteur ne s'est jamais connecté. */
    private Instant miseEnServiceAt;

    @Column(length = 500)
    private String motifMaintenance;

    private Instant retireAt;
    @Column(length = 500)
    private String motifRetrait;

    @Column(nullable = false)
    private Instant creeAt;
    private Instant modifieAt;

    protected Porteur() {
        // pour JPA
    }

    public Porteur(String code, TypePorteur type, String ville, double latitude, double longitude,
                   LocalDate dateMiseEnServicePrevue, Instant maintenant) {
        this.code = code;
        this.type = type;
        this.ville = ville;
        this.latitude = latitude;
        this.longitude = longitude;
        this.dateMiseEnServicePrevue = dateMiseEnServicePrevue;
        this.statut = StatutParc.PLANIFIE;
        this.creeAt = maintenant;
        this.modifieAt = maintenant;
    }

    /** Modifie les caractéristiques : tout sauf le code (identifiant) et la position (voir corrigerPosition et deplacer). */
    public void modifier(TypePorteur nouveauType, LocalDate nouvelleDatePrevue, Instant maintenant) {
        exigerNonRetire("modifier");
        this.type = nouveauType;
        this.dateMiseEnServicePrevue = nouvelleDatePrevue;
        this.modifieAt = maintenant;
    }

    /**
     * Corrige une erreur de saisie de position, sans trace dans l'historique.
     * Réservé à un Porteur PLANIFIE : une fois installé, il ne bouge plus que par un déplacement.
     */
    public void corrigerPosition(String nouvelleVille, double nouvelleLatitude, double nouvelleLongitude,
                                 Instant maintenant) {
        if (statut != StatutParc.PLANIFIE) {
            throw new OperationRefuseeException(
                    "La position de %s ne peut plus être corrigée (%s) : utilisez un déplacement".formatted(code, statut));
        }
        this.ville = nouvelleVille;
        this.latitude = nouvelleLatitude;
        this.longitude = nouvelleLongitude;
        this.modifieAt = maintenant;
    }

    public boolean estA(String autreVille, double autreLatitude, double autreLongitude) {
        return ville.equals(autreVille) && latitude == autreLatitude && longitude == autreLongitude;
    }

    /** Change la position et renvoie la trace à conserver dans l'historique. */
    public Deplacement deplacer(String nouvelleVille, double nouvelleLatitude, double nouvelleLongitude,
                                String motif, Instant maintenant) {
        exigerNonRetire("déplacer");
        if (estA(nouvelleVille, nouvelleLatitude, nouvelleLongitude)) {
            throw new OperationRefuseeException("Le Porteur %s est déjà à cette position".formatted(code));
        }
        Deplacement trace = new Deplacement(code, ville, latitude, longitude,
                nouvelleVille, nouvelleLatitude, nouvelleLongitude, motif, maintenant);
        this.ville = nouvelleVille;
        this.latitude = nouvelleLatitude;
        this.longitude = nouvelleLongitude;
        this.modifieAt = maintenant;
        return trace;
    }

    public void mettreEnMaintenance(String motif, Instant maintenant) {
        if (statut != StatutParc.EN_SERVICE) {
            throw new OperationRefuseeException(
                    "Seul un Porteur en service peut passer en maintenance (%s est %s)".formatted(code, statut));
        }
        this.statut = StatutParc.EN_MAINTENANCE;
        this.motifMaintenance = motif;
        this.modifieAt = maintenant;
    }

    public void terminerMaintenance(Instant maintenant) {
        if (statut != StatutParc.EN_MAINTENANCE) {
            throw new OperationRefuseeException("Le Porteur %s n'est pas en maintenance".formatted(code));
        }
        this.statut = StatutParc.EN_SERVICE;
        this.motifMaintenance = null;
        this.modifieAt = maintenant;
    }

    /** Archivage : la fiche et son historique sont conservés. */
    public void retirer(String motif, Instant maintenant) {
        exigerNonRetire("retirer");
        this.statut = StatutParc.RETIRE;
        this.motifMaintenance = null;
        this.motifRetrait = motif;
        this.retireAt = maintenant;
        this.modifieAt = maintenant;
    }

    /**
     * Premier message reçu par la Télémétrie.
     *
     * @return true si le Porteur vient de passer de PLANIFIE à EN_SERVICE
     */
    public boolean enregistrerPremiereConnexion(Instant recueA) {
        if (miseEnServiceAt == null) {
            miseEnServiceAt = recueA;
        }
        if (statut == StatutParc.PLANIFIE) {
            statut = StatutParc.EN_SERVICE;
            modifieAt = recueA;
            return true;
        }
        return false;
    }

    /** Suppression définitive : réservée aux erreurs de saisie, jamais pour un Porteur déjà connecté. */
    public boolean estSupprimable() {
        return statut == StatutParc.PLANIFIE && miseEnServiceAt == null;
    }

    private void exigerNonRetire(String action) {
        if (statut == StatutParc.RETIRE) {
            throw new OperationRefuseeException("Impossible de %s le Porteur %s : il est retiré".formatted(action, code));
        }
    }

    public String getCode() { return code; }
    public TypePorteur getType() { return type; }
    public String getVille() { return ville; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public StatutParc getStatut() { return statut; }
    public LocalDate getDateMiseEnServicePrevue() { return dateMiseEnServicePrevue; }
    public Instant getMiseEnServiceAt() { return miseEnServiceAt; }
    public String getMotifMaintenance() { return motifMaintenance; }
    public Instant getRetireAt() { return retireAt; }
    public String getMotifRetrait() { return motifRetrait; }
    public Instant getCreeAt() { return creeAt; }
    public Instant getModifieAt() { return modifieAt; }
}
