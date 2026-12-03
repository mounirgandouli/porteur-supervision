package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.AlerteInfo;
import tn.tukhnanutha.rapports.domaine.Periode.Tranche;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Alertes ouvertes sur la période : volumes par sévérité et par filiale, délais d'acquittement et de résolution. */
public final class CalculAlertes {

    private CalculAlertes() {
    }

    static final List<String> SEVERITES = List.of("CRITIQUE", "MAJEURE", "MINEURE");

    /**
     * @param delaiMoyenAcquittementMin moyenne sur les alertes acquittées (minutes), null s'il n'y en a pas
     * @param delaiMoyenResolutionMin   moyenne sur les alertes résolues (minutes), null s'il n'y en a pas
     */
    public record Resultat(int total, Map<String, Integer> parSeverite, Map<String, Integer> parFiliale,
                           Double delaiMoyenAcquittementMin, Double delaiMoyenResolutionMin, List<Point> evolution) {
    }

    /**
     * @param alertes alertes ouvertes sur la période, déjà réduites au périmètre de l'utilisateur
     * @param filiale filiale d'un responsable (seule sa ligne apparaît dans « par filiale »), null sinon
     */
    public static Resultat calculer(List<AlerteInfo> alertes, List<Tranche> tranches, Filiale filiale) {
        Map<String, Integer> parSeverite = new LinkedHashMap<>();
        SEVERITES.forEach(s -> parSeverite.put(s, 0));
        alertes.forEach(a -> parSeverite.merge(a.severite(), 1, Integer::sum));

        Map<String, Integer> parFiliale = new LinkedHashMap<>();
        for (Filiale f : Filiale.values()) {
            // TPOT voit tout : on lui montre la répartition entre les filiales métier, sans ligne « TPOT »
            if (f.voitTout() || f.metriques().isEmpty() || (filiale != null && !filiale.voitTout() && f != filiale)) {
                continue;
            }
            parFiliale.put(f.name(), (int) alertes.stream().filter(a -> f.concerne(a.metrique())).count());
        }

        Double acquittement = moyenneMinutes(alertes.stream()
                .filter(a -> a.acquitteeAt() != null)
                .map(a -> Duration.between(a.ouverteAt(), a.acquitteeAt())).toList());
        Double resolution = moyenneMinutes(alertes.stream()
                .filter(a -> a.resolueAt() != null)
                .map(a -> Duration.between(a.ouverteAt(), a.resolueAt())).toList());

        List<Point> evolution = tranches.stream()
                .map(t -> new Point(t.libelle(), (double) alertes.stream()
                        .filter(a -> !a.ouverteAt().isBefore(t.debut()) && a.ouverteAt().isBefore(t.fin())).count()))
                .toList();
        return new Resultat(alertes.size(), parSeverite, parFiliale, acquittement, resolution, evolution);
    }

    static Double moyenneMinutes(List<Duration> durees) {
        return durees.isEmpty() ? null
                : Point.arrondir(durees.stream().mapToLong(Duration::toMillis).average().orElse(0) / 60_000.0);
    }
}
