package tn.tukhnanutha.alertes.domaine;

import java.util.Locale;

/**
 * Alerte préventive (BF8), sans dépendance à Spring : ouverte quand l'IA prévoit moins de 3 h d'autonomie ou un risque
 * de panne au-dessus de 70/100 ; résolue seulement quand la prédiction est franchement revenue à la normale (4 h,
 * 60/100), pour ne pas ouvrir et fermer une alerte à chaque mesure autour du seuil.
 */
public final class ReglePreventive {

    public static final double SEUIL_AUTONOMIE_DEFAUT_H = 3;
    public static final int SEUIL_RISQUE_DEFAUT = 70;
    /** Marge de retour à la normale : au-dessus du seuil d'autonomie, en dessous du seuil de risque. */
    static final double MARGE_AUTONOMIE_H = 1;
    static final int MARGE_RISQUE = 10;
    public static final String NOM_AUTONOMIE = "Prédiction IA : autonomie";
    public static final String NOM_RISQUE = "Prédiction IA : risque de panne";
    private static final int LONGUEUR_MESSAGE = 300;

    public enum Decision { DECLENCHEE, NORMALE, INCHANGEE }

    private final double seuilAutonomieH;
    private final int seuilRisque;

    /** Seuils lus de la configuration (IA_SEUIL_AUTONOMIE_H, IA_SEUIL_RISQUE), les mêmes que ceux d'ia-service. */
    public ReglePreventive(double seuilAutonomieH, int seuilRisque) {
        if (seuilAutonomieH <= 0 || seuilRisque <= MARGE_RISQUE || seuilRisque > 100) {
            throw new IllegalArgumentException("Seuils préventifs invalides : autonomie " + seuilAutonomieH
                    + " h, risque " + seuilRisque);
        }
        this.seuilAutonomieH = seuilAutonomieH;
        this.seuilRisque = seuilRisque;
    }

    public static ReglePreventive parDefaut() {
        return new ReglePreventive(SEUIL_AUTONOMIE_DEFAUT_H, SEUIL_RISQUE_DEFAUT);
    }

    public double seuilAutonomieH() {
        return seuilAutonomieH;
    }

    public int seuilRisque() {
        return seuilRisque;
    }

    /** @param autonomieH null si l'IA ne l'a pas estimée */
    public Decision evaluer(Double autonomieH, int risque) {
        if ((autonomieH != null && autonomieH < seuilAutonomieH) || risque > seuilRisque) {
            return Decision.DECLENCHEE;
        }
        if ((autonomieH == null || autonomieH >= seuilAutonomieH + MARGE_AUTONOMIE_H) && risque <= seuilRisque - MARGE_RISQUE) {
            return Decision.NORMALE;
        }
        return Decision.INCHANGEE;
    }

    public boolean parAutonomie(Double autonomieH) {
        return autonomieH != null && autonomieH < seuilAutonomieH;
    }

    /** Métrique en cause (routage par filiale) ; une métrique inconnue ou absente revient à la batterie. */
    public static Metrique metrique(String metriqueAlerte) {
        if (metriqueAlerte == null) {
            return Metrique.BATTERIE_PCT;
        }
        try {
            return Metrique.valueOf(metriqueAlerte);
        } catch (IllegalArgumentException e) {
            return Metrique.BATTERIE_PCT;
        }
    }

    /** « Autonomie prévue 2,4 h, risque 35/100 : <explication de l'IA> », tronqué à 300 caractères. */
    public String message(Double autonomieH, int risque, String explication) {
        String debut = parAutonomie(autonomieH)
                ? "Autonomie prévue " + String.format(Locale.FRANCE, "%.1f", autonomieH) + " h, risque " + risque + "/100"
                : "Risque de panne " + risque + "/100";
        String texte = explication == null || explication.isBlank() ? debut : debut + " : " + explication;
        return texte.length() <= LONGUEUR_MESSAGE ? texte : texte.substring(0, LONGUEUR_MESSAGE - 1) + "…";
    }
}
