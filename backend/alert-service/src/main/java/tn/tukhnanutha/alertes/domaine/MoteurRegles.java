package tn.tukhnanutha.alertes.domaine;

import java.util.EnumMap;
import java.util.Map;

/**
 * Évalue les règles sur une observation (valeurs des métriques d'un Porteur).
 * Sans dépendance à Spring : testable unitairement.
 */
public class MoteurRegles {

    public enum Resultat {
        /** La condition de la règle est remplie : il faut une alerte active. */
        DECLENCHEE,
        /** La métrique est observée et dans les seuils : une alerte active doit être résolue. */
        NORMALE,
        /** Règle inactive ou métrique absente de l'observation : on ne touche à rien. */
        NON_APPLICABLE
    }

    public Resultat evaluer(RegleAlerte regle, Map<Metrique, Double> valeurs) {
        if (!regle.isActive()) {
            return Resultat.NON_APPLICABLE;
        }
        Double valeur = valeurs.get(regle.getMetrique());
        if (valeur == null) {
            return Resultat.NON_APPLICABLE;
        }
        return regle.getOperateur().estVerifie(valeur, regle.getSeuil()) ? Resultat.DECLENCHEE : Resultat.NORMALE;
    }

    /** « Batterie faible : 18,5 % (seuil < 20 %) », ou le nom seul pour une métrique booléenne. */
    public String message(RegleAlerte regle, double valeur) {
        if (regle.getMetrique().estBooleenne()) {
            return regle.getNom();
        }
        return "%s : %s (seuil %s)".formatted(regle.getNom(), regle.getMetrique().formater(valeur), regle.condition());
    }

    /**
     * Valeurs observées dans une mesure. ECRAN_ACTIF n'est fourni que pour un Porteur avec écran :
     * une règle « écran éteint » ne concerne jamais un type D.
     */
    public static Map<Metrique, Double> valeursMesure(boolean avecEcran, double batteriePct, double debitMbps,
                                                     double consommationW, double temperatureC,
                                                     int utilisateursWifi, boolean ecranActif) {
        Map<Metrique, Double> valeurs = new EnumMap<>(Metrique.class);
        valeurs.put(Metrique.BATTERIE_PCT, batteriePct);
        valeurs.put(Metrique.DEBIT_MBPS, debitMbps);
        valeurs.put(Metrique.CONSOMMATION_W, consommationW);
        valeurs.put(Metrique.TEMPERATURE_C, temperatureC);
        valeurs.put(Metrique.UTILISATEURS_WIFI, (double) utilisateursWifi);
        if (avecEcran) {
            valeurs.put(Metrique.ECRAN_ACTIF, ecranActif ? 1.0 : 0.0);
        }
        return valeurs;
    }

    /** Valeur de HORS_LIGNE après un changement de statut technique. */
    public static Map<Metrique, Double> valeursStatut(boolean horsLigne) {
        return Map.of(Metrique.HORS_LIGNE, horsLigne ? 1.0 : 0.0);
    }
}
