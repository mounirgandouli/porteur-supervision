package tn.tukhnanutha.campagnes.domaine;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Créneau quotidien [debut, fin) exprimé en heure de diffusion (simulée par défaut). Il peut franchir minuit
 * (22:00–02:00). Durée minimale 15 minutes.
 */
public record Creneau(LocalTime debut, LocalTime fin) {

    public static final int DUREE_MINIMALE_MIN = 15;

    public Creneau {
        if (debut == null || fin == null) {
            throw new DonneesInvalidesException("Un créneau doit avoir une heure de début et une heure de fin");
        }
        debut = debut.withSecond(0).withNano(0);
        fin = fin.withSecond(0).withNano(0);
        if (debut.equals(fin)) {
            throw new DonneesInvalidesException("Le début et la fin du créneau doivent être différents");
        }
        if (dureeMinutes(debut, fin) < DUREE_MINIMALE_MIN) {
            throw new DonneesInvalidesException("Un créneau dure au moins " + DUREE_MINIMALE_MIN + " minutes");
        }
    }

    private static int dureeMinutes(LocalTime debut, LocalTime fin) {
        int d = debut.getHour() * 60 + debut.getMinute();
        int f = fin.getHour() * 60 + fin.getMinute();
        return f > d ? f - d : f + 1440 - d;
    }

    public int dureeMinutes() {
        return dureeMinutes(debut, fin);
    }

    public boolean franchitMinuit() {
        return fin.isBefore(debut);
    }

    public boolean contient(LocalTime heure) {
        return franchitMinuit() ? !heure.isBefore(debut) || heure.isBefore(fin)
                : !heure.isBefore(debut) && heure.isBefore(fin);
    }

    /** Intervalles linéaires [a, b) en minutes depuis minuit (deux si le créneau franchit minuit). */
    private List<int[]> intervalles() {
        int d = debut.getHour() * 60 + debut.getMinute();
        int f = fin.getHour() * 60 + fin.getMinute();
        List<int[]> r = new ArrayList<>();
        if (franchitMinuit()) {
            r.add(new int[] {d, 1440});
            if (f > 0) {
                r.add(new int[] {0, f});
            }
        } else {
            r.add(new int[] {d, f});
        }
        return r;
    }

    /** Deux créneaux contigus (fin = début) ne se chevauchent pas. */
    public boolean chevauche(Creneau autre) {
        for (int[] a : intervalles()) {
            for (int[] b : autre.intervalles()) {
                if (a[0] < b[1] && b[0] < a[1]) {
                    return true;
                }
            }
        }
        return false;
    }

    public String libelle() {
        return debut + "–" + fin;
    }
}
