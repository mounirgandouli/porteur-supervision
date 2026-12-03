package tn.tukhnanutha.campagnes.domaine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Période de dates (jours réels, fuseau Africa/Tunis), bornes incluses, 366 jours au plus. */
public record PeriodeCampagne(LocalDate debut, LocalDate fin) {

    public static final int DUREE_MAX_JOURS = 366;

    public PeriodeCampagne {
        if (debut == null || fin == null) {
            throw new DonneesInvalidesException("Les dates de début et de fin sont obligatoires");
        }
        if (fin.isBefore(debut)) {
            throw new DonneesInvalidesException("La date de fin précède la date de début");
        }
        if (ChronoUnit.DAYS.between(debut, fin) + 1 > DUREE_MAX_JOURS) {
            throw new DonneesInvalidesException("Une campagne dure " + DUREE_MAX_JOURS + " jours au plus");
        }
    }

    public boolean contient(LocalDate jour) {
        return !jour.isBefore(debut) && !jour.isAfter(fin);
    }

    public boolean chevauche(PeriodeCampagne autre) {
        return !fin.isBefore(autre.debut) && !autre.fin.isBefore(debut);
    }

    public long jours() {
        return ChronoUnit.DAYS.between(debut, fin) + 1;
    }
}
