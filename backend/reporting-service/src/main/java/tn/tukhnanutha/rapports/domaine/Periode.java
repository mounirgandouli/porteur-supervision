package tn.tukhnanutha.rapports.domaine;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** Périodes proposées par le tableau de bord. */
public enum Periode {
    AUJOURDHUI,
    SEPT_JOURS,
    TRENTE_JOURS,
    PERSONNALISEE;

    /** Une période personnalisée couvre 90 jours au plus. */
    public static final int JOURS_MAX = 90;

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter JOUR_COURT = DateTimeFormatter.ofPattern("dd/MM");

    /** Tranche d'un graphique d'évolution (une heure pour « aujourd'hui », un jour sinon). */
    public record Tranche(String libelle, Instant debut, Instant fin) {
    }

    /** Période résolue : bornes [debut, fin[ et tranches des graphiques. */
    public record Calculee(Periode periode, String libelle, Instant debut, Instant fin, List<Tranche> tranches) {

        public boolean contient(Instant t) {
            return t != null && !t.isBefore(debut) && t.isBefore(fin);
        }
    }

    /**
     * @param debut,fin jours inclus, seulement pour PERSONNALISEE
     * @throws IllegalArgumentException période personnalisée incomplète, inversée ou trop longue
     */
    public Calculee calculer(LocalDate debut, LocalDate fin, Instant maintenant, ZoneId zone) {
        LocalDate aujourdhui = maintenant.atZone(zone).toLocalDate();
        return switch (this) {
            case AUJOURDHUI -> {
                Instant d = aujourdhui.atStartOfDay(zone).toInstant();
                yield new Calculee(this, "Aujourd'hui (" + JOUR.format(aujourdhui) + ")", d, maintenant,
                        heures(d, maintenant, zone));
            }
            case SEPT_JOURS -> jours(this, "7 derniers jours", aujourdhui.minusDays(6), maintenant, zone);
            case TRENTE_JOURS -> jours(this, "30 derniers jours", aujourdhui.minusDays(29), maintenant, zone);
            case PERSONNALISEE -> {
                if (debut == null || fin == null) {
                    throw new IllegalArgumentException("Période personnalisée : dates de début et de fin obligatoires");
                }
                if (fin.isBefore(debut)) {
                    throw new IllegalArgumentException("Période personnalisée : la fin précède le début");
                }
                if (ChronoUnit.DAYS.between(debut, fin) + 1 > JOURS_MAX) {
                    throw new IllegalArgumentException("Période personnalisée : " + JOURS_MAX + " jours au plus");
                }
                Instant f = fin.plusDays(1).atStartOfDay(zone).toInstant();
                yield jours(this, "Du " + JOUR.format(debut) + " au " + JOUR.format(fin), debut,
                        f.isAfter(maintenant) ? maintenant : f, zone);
            }
        };
    }

    private static Calculee jours(Periode p, String nom, LocalDate premier, Instant fin, ZoneId zone) {
        Instant debut = premier.atStartOfDay(zone).toInstant();
        List<Tranche> tranches = new ArrayList<>();
        for (LocalDate j = premier; j.atStartOfDay(zone).toInstant().isBefore(fin); j = j.plusDays(1)) {
            Instant t = j.atStartOfDay(zone).toInstant();
            Instant suivant = j.plusDays(1).atStartOfDay(zone).toInstant();
            tranches.add(new Tranche(JOUR_COURT.format(j), t, suivant.isAfter(fin) ? fin : suivant));
        }
        String libelle = p == PERSONNALISEE ? nom
                : nom + " (" + JOUR.format(premier) + " au " + JOUR.format(fin.atZone(zone).toLocalDate()) + ")";
        return new Calculee(p, libelle, debut, fin, tranches);
    }

    private static List<Tranche> heures(Instant debut, Instant fin, ZoneId zone) {
        List<Tranche> tranches = new ArrayList<>();
        for (Instant t = debut; t.isBefore(fin); t = t.plus(Duration.ofHours(1))) {
            Instant suivant = t.plus(Duration.ofHours(1));
            ZonedDateTime z = t.atZone(zone);
            tranches.add(new Tranche(String.format("%02dh", z.getHour()), t, suivant.isAfter(fin) ? fin : suivant));
        }
        return tranches;
    }
}
