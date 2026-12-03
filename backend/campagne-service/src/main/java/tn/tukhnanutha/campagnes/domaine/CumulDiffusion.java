package tn.tukhnanutha.campagnes.domaine;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * Temps prévu / diffusé d'un couple (campagne, écran) en secondes simulées, avec la pondération Wi-Fi utilisée pour
 * l'audience et le temps perdu par cause.
 */
public class CumulDiffusion {

    private double prevuS;
    private double diffuseS;
    private double wifiSecondes;
    private final Map<CauseInterruption, Double> perduParCause = new EnumMap<>(CauseInterruption.class);

    /** Reprise après redémarrage : valeurs persistées. */
    public static CumulDiffusion restaurer(double prevuS, double diffuseS, double wifiSecondes,
                                           Map<CauseInterruption, Double> perduParCause) {
        CumulDiffusion c = new CumulDiffusion();
        c.prevuS = prevuS;
        c.diffuseS = diffuseS;
        c.wifiSecondes = wifiSecondes;
        c.perduParCause.putAll(perduParCause);
        return c;
    }

    /** Ajoute {@code dtSimS} secondes simulées d'un créneau en cours. */
    public void ajouter(double dtSimS, Optional<CauseInterruption> cause, int utilisateursWifi) {
        if (dtSimS <= 0) {
            return;
        }
        prevuS += dtSimS;
        if (cause.isEmpty()) {
            diffuseS += dtSimS;
            wifiSecondes += utilisateursWifi * dtSimS;
        } else {
            perduParCause.merge(cause.get(), dtSimS, Double::sum);
        }
    }

    public double prevuS() { return prevuS; }
    public double diffuseS() { return diffuseS; }
    public double wifiSecondes() { return wifiSecondes; }
    public Map<CauseInterruption, Double> perduParCause() { return perduParCause; }

    public double perduS(CauseInterruption cause) { return perduParCause.getOrDefault(cause, 0.0); }

    /** Taux de diffusion (0..1) ; 0 sans temps prévu. */
    public double taux() {
        return prevuS <= 0 ? 0 : Math.min(1, diffuseS / prevuS);
    }

    /** Moyenne des utilisateurs Wi-Fi pendant la diffusion effective. */
    public double audienceMoyenne() {
        return diffuseS <= 0 ? 0 : wifiSecondes / diffuseS;
    }
}
