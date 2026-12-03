package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.IncidentInfo;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * SLA des incidents créés sur la période (BF11), sans Spring : taux de SLA respecté (acquittement et résolution), délais
 * moyens, incidents escaladés, par priorité, par filiale et par technicien.
 *
 * <p>Un délai est « respecté » s'il l'a été à chaque cycle (un dépassement passé d'un incident rouvert reste acquis),
 * « manqué » s'il l'a été ou si l'échéance est dépassée sans l'étape faite, et « en cours » sinon (exclu du taux).
 */
public final class CalculIncidents {

    private CalculIncidents() {
    }

    static final List<String> PRIORITES = List.of("CRITIQUE", "HAUTE", "MOYENNE", "BASSE");

    public enum Respect { RESPECTE, MANQUE, EN_COURS }

    /**
     * @param cle                      priorité, filiale, technicien ou « Tous les incidents »
     * @param tauxAcquittement         % d'acquittements dans le délai parmi les évalués, null s'il n'y en a aucun
     * @param delaiMoyenAcquittementMin minutes entre le début du compte à rebours et l'acquittement, null sans donnée
     * @param escalades1               incidents arrivés au moins au niveau 1
     * @param escalades2               incidents arrivés au niveau 2
     */
    public record Ligne(String cle, int total, int acquittementsRespectes, int acquittementsManques,
                        Double tauxAcquittement, int resolutionsRespectees, int resolutionsManquees,
                        Double tauxResolution, Double delaiMoyenAcquittementMin, Double delaiMoyenResolutionMin,
                        int escalades1, int escalades2) {
    }

    /** @param parTechnicien null quand le périmètre n'inclut pas ce détail (responsables de filiale hors TPOT) */
    public record Resultat(Ligne global, List<Ligne> parPriorite, List<Ligne> parFiliale, List<Ligne> parTechnicien,
                           String synthese) {
    }

    public static Respect acquittement(IncidentInfo i, Instant maintenant) {
        if (i.acquittementManque()) {
            return Respect.MANQUE;
        }
        if (i.acquitteLe() != null) {
            return Respect.RESPECTE;
        }
        return i.echeanceAcquittement() != null && maintenant.isAfter(i.echeanceAcquittement()) ? Respect.MANQUE : Respect.EN_COURS;
    }

    public static Respect resolution(IncidentInfo i, Instant maintenant) {
        if (i.resolutionManquee()) {
            return Respect.MANQUE;
        }
        if (i.resoluLe() != null) {
            return Respect.RESPECTE;
        }
        return i.echeanceResolution() != null && maintenant.isAfter(i.echeanceResolution()) ? Respect.MANQUE : Respect.EN_COURS;
    }

    public static Resultat calculer(List<IncidentInfo> incidents, Instant maintenant, boolean avecTechniciens) {
        Ligne global = ligne("Tous les incidents", incidents, maintenant);

        List<Ligne> parPriorite = PRIORITES.stream()
                .map(p -> ligne(p, filtrer(incidents, i -> p.equals(i.priorite())), maintenant)).toList();

        List<Ligne> parFiliale = new ArrayList<>();
        for (Filiale f : Filiale.values()) {
            if (f.metriques() == null || f.metriques().isEmpty()) {
                continue; // TPOT = tous les incidents (ligne globale), TDC n'a aucune alerte
            }
            List<IncidentInfo> siens = filtrer(incidents, i -> i.metriques().stream().anyMatch(f::concerne));
            if (!siens.isEmpty()) {
                parFiliale.add(ligne(f.name(), siens, maintenant));
            }
        }

        List<Ligne> parTechnicien = null;
        if (avecTechniciens) {
            Map<String, List<IncidentInfo>> parTech = new TreeMap<>();
            incidents.forEach(i -> i.techniciens().forEach(t -> parTech.computeIfAbsent(t, k -> new ArrayList<>()).add(i)));
            parTechnicien = parTech.entrySet().stream().map(e -> ligne(e.getKey(), e.getValue(), maintenant))
                    .sorted(Comparator.comparing(Ligne::total).reversed().thenComparing(Ligne::cle)).toList();
        }
        return new Resultat(global, parPriorite, parFiliale, parTechnicien, synthese(global));
    }

    static Ligne ligne(String cle, List<IncidentInfo> incidents, Instant maintenant) {
        int ackOk = 0, ackKo = 0, resOk = 0, resKo = 0;
        for (IncidentInfo i : incidents) {
            switch (acquittement(i, maintenant)) {
                case RESPECTE -> ackOk++;
                case MANQUE -> ackKo++;
                default -> { }
            }
            switch (resolution(i, maintenant)) {
                case RESPECTE -> resOk++;
                case MANQUE -> resKo++;
                default -> { }
            }
        }
        List<Duration> delaisAck = incidents.stream().filter(i -> i.acquitteLe() != null && i.debutSla() != null)
                .map(i -> Duration.between(i.debutSla(), i.acquitteLe())).filter(d -> !d.isNegative()).toList();
        List<Duration> delaisRes = incidents.stream().filter(i -> i.resoluLe() != null && i.debutSla() != null)
                .map(i -> Duration.between(i.debutSla(), i.resoluLe())).filter(d -> !d.isNegative()).toList();
        return new Ligne(cle, incidents.size(), ackOk, ackKo, Point.pourcentage(ackOk, ackOk + ackKo),
                resOk, resKo, Point.pourcentage(resOk, resOk + resKo), minutes(delaisAck), minutes(delaisRes),
                (int) incidents.stream().filter(i -> i.escaladeMax() != null).count(),
                (int) incidents.stream().filter(i -> "ESCALADE_2".equals(i.escaladeMax())).count());
    }

    private static Double minutes(List<Duration> durees) {
        return durees.isEmpty() ? null
                : Point.arrondir(durees.stream().mapToLong(Duration::toMillis).average().orElse(0) / 60_000.0);
    }

    private static List<IncidentInfo> filtrer(List<IncidentInfo> incidents, Predicate<IncidentInfo> condition) {
        return incidents.stream().filter(condition).collect(Collectors.toList());
    }

    static String synthese(Ligne g) {
        if (g.total() == 0) {
            return "Aucun incident sur la période.";
        }
        StringBuilder s = new StringBuilder(g.total() + (g.total() > 1 ? " incidents" : " incident") + " sur la période");
        if (g.tauxAcquittement() != null) {
            s.append(" : ").append(pct(g.tauxAcquittement())).append(" des acquittements dans le délai");
            if (g.tauxResolution() != null) {
                s.append(" et ").append(pct(g.tauxResolution())).append(" des résolutions dans le délai");
            }
        } else if (g.tauxResolution() != null) {
            s.append(" : ").append(pct(g.tauxResolution())).append(" des résolutions dans le délai");
        }
        s.append(g.escalades1() == 0 ? " ; aucun incident escaladé."
                : " ; " + g.escalades1() + (g.escalades1() > 1 ? " incidents escaladés" : " incident escaladé")
                + (g.escalades2() > 0 ? " (dont " + g.escalades2() + " jusqu'à la Direction)." : "."));
        return s.toString();
    }

    private static String pct(double x) {
        return (x == Math.rint(x) ? String.format(java.util.Locale.FRANCE, "%.0f", x)
                : String.format(java.util.Locale.FRANCE, "%.1f", x)) + " %";
    }
}
