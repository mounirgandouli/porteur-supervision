package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.InterventionInfo;

import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Interventions créées sur la période : volumes, délai moyen de résolution (création → fin), par technicien. */
public final class CalculInterventions {

    private CalculInterventions() {
    }

    static final List<String> STATUTS = List.of("PLANIFIEE", "EN_COURS", "TERMINEE", "ANNULEE");
    static final String NON_ASSIGNEE = "(non assignée)";

    /** @param delaiMoyenResolutionH moyenne sur ses interventions terminées (heures), null s'il n'y en a pas */
    public record ParTechnicien(String technicien, String nom, int total, int terminees, Double delaiMoyenResolutionH) {
    }

    public record Resultat(int total, Map<String, Integer> parStatut, Double delaiMoyenResolutionH,
                           List<ParTechnicien> parTechnicien) {
    }

    public static Resultat calculer(List<InterventionInfo> interventions) {
        Map<String, Integer> parStatut = new LinkedHashMap<>();
        STATUTS.forEach(s -> parStatut.put(s, 0));
        interventions.forEach(i -> parStatut.merge(i.statut(), 1, Integer::sum));

        Map<String, List<InterventionInfo>> parTech = interventions.stream()
                .collect(Collectors.groupingBy(i -> i.technicien() == null ? NON_ASSIGNEE : i.technicien()));
        List<ParTechnicien> techniciens = parTech.entrySet().stream()
                .map(e -> {
                    List<InterventionInfo> liste = e.getValue();
                    String nom = liste.stream().map(InterventionInfo::technicienNom).filter(n -> n != null)
                            .findFirst().orElse(e.getKey());
                    return new ParTechnicien(e.getKey(), nom, liste.size(), (int) terminees(liste).count(),
                            delaiMoyen(liste));
                })
                // les techniciens nommés d'abord (les plus sollicités en tête), la ligne « non assignée » à la fin
                .sorted(Comparator.comparing((ParTechnicien p) -> NON_ASSIGNEE.equals(p.technicien()))
                        .thenComparing(Comparator.comparing(ParTechnicien::total).reversed())
                        .thenComparing(ParTechnicien::technicien))
                .toList();
        return new Resultat(interventions.size(), parStatut, delaiMoyen(interventions), techniciens);
    }

    private static java.util.stream.Stream<InterventionInfo> terminees(List<InterventionInfo> liste) {
        return liste.stream().filter(i -> "TERMINEE".equals(i.statut()) && i.dateFin() != null);
    }

    private static Double delaiMoyen(List<InterventionInfo> liste) {
        List<Duration> durees = terminees(liste).map(i -> Duration.between(i.creeLe(), i.dateFin())).toList();
        return durees.isEmpty() ? null
                : Point.arrondir(durees.stream().mapToLong(Duration::toMillis).average().orElse(0) / 3_600_000.0);
    }
}
