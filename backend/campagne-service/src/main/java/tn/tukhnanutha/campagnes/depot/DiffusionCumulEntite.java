package tn.tukhnanutha.campagnes.depot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import tn.tukhnanutha.campagnes.domaine.CauseInterruption;
import tn.tukhnanutha.campagnes.domaine.CumulDiffusion;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/** Temps prévu / diffusé d'un couple (campagne, écran), en secondes simulées. */
@Entity
@Table(name = "diffusion_cumul")
public class DiffusionCumulEntite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "campagne_id")
    private Long campagneId;
    @Column(name = "porteur_code")
    private String porteurCode;
    @Column(name = "prevu_s")
    private double prevuS;
    @Column(name = "diffuse_s")
    private double diffuseS;
    @Column(name = "wifi_s")
    private double wifiS;
    @Column(name = "perdu_hors_ligne_s")
    private double perduHorsLigneS;
    @Column(name = "perdu_ecran_eteint_s")
    private double perduEcranEteintS;
    @Column(name = "perdu_panne_s")
    private double perduPanneS;
    @Column(name = "perdu_maintenance_s")
    private double perduMaintenanceS;
    @Column(name = "perdu_contenu_s")
    private double perduContenuS;
    @Column(name = "maj_le")
    private Instant majLe;

    protected DiffusionCumulEntite() {
    }

    public DiffusionCumulEntite(Long campagneId, String porteurCode) {
        this.campagneId = campagneId;
        this.porteurCode = porteurCode;
    }

    public void ecrire(CumulDiffusion c, Instant maintenant) {
        prevuS = c.prevuS();
        diffuseS = Math.min(c.diffuseS(), c.prevuS());
        wifiS = c.wifiSecondes();
        perduHorsLigneS = c.perduS(CauseInterruption.HORS_LIGNE);
        perduEcranEteintS = c.perduS(CauseInterruption.ECRAN_ETEINT);
        perduPanneS = c.perduS(CauseInterruption.PANNE);
        perduMaintenanceS = c.perduS(CauseInterruption.MAINTENANCE);
        perduContenuS = c.perduS(CauseInterruption.CONTENU_NON_AFFICHE);
        majLe = maintenant;
    }

    public CumulDiffusion versDomaine() {
        Map<CauseInterruption, Double> perdu = new EnumMap<>(CauseInterruption.class);
        perdu.put(CauseInterruption.HORS_LIGNE, perduHorsLigneS);
        perdu.put(CauseInterruption.ECRAN_ETEINT, perduEcranEteintS);
        perdu.put(CauseInterruption.PANNE, perduPanneS);
        perdu.put(CauseInterruption.MAINTENANCE, perduMaintenanceS);
        perdu.put(CauseInterruption.CONTENU_NON_AFFICHE, perduContenuS);
        perdu.values().removeIf(v -> v <= 0);
        return CumulDiffusion.restaurer(prevuS, diffuseS, wifiS, perdu);
    }

    public Long getCampagneId() { return campagneId; }
    public String getPorteurCode() { return porteurCode; }
}
