package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.Audience;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Audience Wi-Fi : utilisateurs connectés simultanément, en moyenne. Pour un groupe de Porteurs (ville, heure),
 * c'est la somme des moyennes de chaque Porteur (« combien de personnes connectées à un instant donné »).
 */
public final class CalculAudience {

    private CalculAudience() {
    }

    /**
     * @param moyenneSimultanee utilisateurs simultanés en moyenne sur tout le parc filtré
     * @param parHeure          24 points, 00h à 23h (heure simulée de la journée)
     */
    public record Resultat(Double moyenneSimultanee, List<Point> parVille, List<Point> parHeure) {
    }

    public static Resultat calculer(List<Horaire> horaires, List<Audience> audiences, Map<String, String> villes) {
        Map<String, Double> moyenneParPorteur = moyennes(horaires.stream()
                .collect(Collectors.groupingBy(Horaire::code,
                        Collectors.teeing(Collectors.summingLong(Horaire::sommeUtilisateurs),
                                Collectors.summingLong(Horaire::nbMesures), (s, n) -> new long[]{s, n}))));

        Map<String, Double> parVille = new TreeMap<>();
        moyenneParPorteur.forEach((code, m) -> parVille.merge(villes.getOrDefault(code, "?"), m, Double::sum));

        List<Point> parHeure = new ArrayList<>();
        for (int h = 0; h < 24; h++) {
            int heure = h;
            Map<String, Double> moyennes = moyennes(audiences.stream().filter(a -> a.heureSimulee() == heure)
                    .collect(Collectors.groupingBy(Audience::code,
                            Collectors.teeing(Collectors.summingLong(Audience::sommeUtilisateurs),
                                    Collectors.summingLong(Audience::nbMesures), (s, n) -> new long[]{s, n}))));
            parHeure.add(new Point(String.format("%02dh", h),
                    moyennes.isEmpty() ? null : Point.arrondir(moyennes.values().stream().mapToDouble(d -> d).sum())));
        }
        Double total = moyenneParPorteur.isEmpty() ? null
                : Point.arrondir(moyenneParPorteur.values().stream().mapToDouble(d -> d).sum());
        return new Resultat(total,
                parVille.entrySet().stream().map(e -> new Point(e.getKey(), Point.arrondir(e.getValue()))).toList(),
                parHeure);
    }

    private static Map<String, Double> moyennes(Map<String, long[]> sommes) {
        Map<String, Double> m = new TreeMap<>();
        sommes.forEach((code, s) -> {
            if (s[1] > 0) {
                m.put(code, (double) s[0] / s[1]);
            }
        });
        return m;
    }
}
