package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.AlerteTypee;
import tn.tukhnanutha.rapports.domaine.Donnees.PredictionInfo;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * IA prédictive (BF8) : pannes anticipées et temps gagné, Porteurs les plus à risque.
 * <p>
 * Une panne est l'ouverture d'une alerte de règle MAJEURE ou CRITIQUE sur un Porteur qui n'en avait pas déjà une active
 * (« Batterie critique » qui suit « Batterie faible » ne compte pas deux fois). Elle est anticipée si une alerte
 * préventive de l'IA était ouverte sur le même Porteur avant elle (au plus 6 h avant) et encore active à ce moment ;
 * le temps gagné est l'écart entre les deux ouvertures (temps réel).
 */
public final class CalculPredictions {

    static final Set<String> GRAVES = Set.of("MAJEURE", "CRITIQUE");
    static final Duration FENETRE = Duration.ofHours(6);
    static final int TOP = 5;

    public record PanneAnticipee(String code, String metrique, Instant panneAt, Instant preventiveAt, double gainSecondes) {
    }

    public record PorteurRisque(String code, String ville, String type, int risque, Double autonomieH,
                                Double batteriePct, String explication, Instant horodatage,
                                Instant calculeeLe, Instant expireLe, String fraicheur) {
    }

    /**
     * @param pannes               pannes de la période
     * @param anticipees           pannes précédées d'une alerte préventive
     * @param tauxAnticipation     % des pannes anticipées, null sans panne
     * @param gainMoyenSecondes    temps gagné moyen (réel) avant la panne, null sans panne anticipée
     * @param alertesPreventives   alertes préventives ouvertes sur la période
     * @param porteursARisque      les 5 Porteurs au risque le plus élevé (dernière prédiction)
     * @param synthese             phrase pour la synthèse
     */
    public record Resultat(int pannes, int anticipees, Double tauxAnticipation, Double gainMoyenSecondes,
                           String gainMoyenTexte, int alertesPreventives, List<PorteurRisque> porteursARisque,
                           List<PanneAnticipee> detail, String synthese) {
    }

    private CalculPredictions() {
    }

    /**
     * @param alertes     alertes (règles et préventives) ouvertes de début − 6 h à fin
     * @param predictions dernière prédiction de chaque Porteur
     */
    public static Resultat calculer(List<AlerteTypee> alertes, Instant debut, Instant fin,
                                    List<PredictionInfo> predictions, Instant maintenant) {
        List<AlerteTypee> regles = alertes.stream().filter(a -> !a.preventive() && GRAVES.contains(a.severite()))
                .sorted(Comparator.comparing(AlerteTypee::ouverteAt)).toList();
        List<AlerteTypee> preventives = alertes.stream().filter(AlerteTypee::preventive).toList();

        int pannes = 0;
        List<PanneAnticipee> detail = new ArrayList<>();
        for (AlerteTypee a : regles) {
            if (a.ouverteAt().isBefore(debut) || !a.ouverteAt().isBefore(fin) || dejaEnPanne(a, regles)) {
                continue;
            }
            pannes++;
            preventives.stream()
                    .filter(p -> p.code().equals(a.code()) && p.ouverteAt().isBefore(a.ouverteAt())
                            && !p.ouverteAt().isBefore(a.ouverteAt().minus(FENETRE))
                            && (p.resolueAt() == null || !p.resolueAt().isBefore(a.ouverteAt())))
                    .min(Comparator.comparing(AlerteTypee::ouverteAt))
                    .ifPresent(p -> detail.add(new PanneAnticipee(a.code(), a.metrique(), a.ouverteAt(), p.ouverteAt(),
                            Duration.between(p.ouverteAt(), a.ouverteAt()).toMillis() / 1000.0)));
        }
        Double taux = pannes == 0 ? null : Point.arrondir(100.0 * detail.size() / pannes);
        Double gain = detail.isEmpty() ? null
                : Point.arrondir(detail.stream().mapToDouble(PanneAnticipee::gainSecondes).average().orElse(0));
        int ouvertes = (int) preventives.stream()
                .filter(p -> !p.ouverteAt().isBefore(debut) && p.ouverteAt().isBefore(fin)).count();

        List<PorteurRisque> top = predictions.stream()
                .filter(p -> p.estActuelle(maintenant))
                .sorted(Comparator.comparingInt(PredictionInfo::risque).reversed()
                        .thenComparing(p -> p.autonomieH() == null ? Double.MAX_VALUE : p.autonomieH()))
                .limit(TOP)
                .map(p -> new PorteurRisque(p.code(), p.ville(), p.type(), p.risque(), p.autonomieH(), p.batteriePct(),
                        p.explication(), p.horodatage(), p.calculeeLe(), p.expireLe(), "ACTUELLE"))
                .toList();

        return new Resultat(pannes, detail.size(), taux, gain, gain == null ? null : duree(gain), ouvertes, top,
                detail, synthese(pannes, detail.size(), taux, gain, top));
    }

    /** Une autre alerte grave du même Porteur était déjà active : même épisode de panne. */
    private static boolean dejaEnPanne(AlerteTypee a, List<AlerteTypee> regles) {
        return regles.stream().anyMatch(b -> b != a && b.code().equals(a.code()) && b.ouverteAt().isBefore(a.ouverteAt())
                && (b.resolueAt() == null || b.resolueAt().isAfter(a.ouverteAt())));
    }

    /** « 42 s », « 4 min 10 s », « 2 h 05 ». */
    public static String duree(double secondes) {
        long s = Math.round(secondes);
        if (s < 60) {
            return s + " s";
        }
        if (s < 3600) {
            return (s / 60) + " min" + (s % 60 == 0 ? "" : " " + (s % 60) + " s");
        }
        return (s / 3600) + " h " + String.format("%02d", (s % 3600) / 60);
    }

    static String synthese(int pannes, int anticipees, Double taux, Double gain, List<PorteurRisque> top) {
        StringBuilder phrase = new StringBuilder();
        if (pannes == 0) {
            phrase.append("Aucune panne sur la période");
        } else {
            phrase.append("L'IA a anticipé ").append(anticipees).append(" panne").append(anticipees > 1 ? "s" : "")
                    .append(" sur ").append(pannes).append(" (")
                    .append(String.format(Locale.FRANCE, "%.0f", taux)).append(" %)");
            if (gain != null) {
                phrase.append(", en moyenne ").append(duree(gain)).append(" avant l'alerte");
            }
        }
        if (!top.isEmpty() && top.get(0).risque() > 0) {
            PorteurRisque p = top.get(0);
            phrase.append(" ; le Porteur le plus à risque est ").append(p.code())
                    .append(p.ville() != null ? " (" + p.ville() + ")" : "").append(", ").append(p.risque()).append("/100");
        }
        return phrase.append(".").toString();
    }
}
