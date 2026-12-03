package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.Point;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Sens;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Tendance;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Écriture en français simple : nombres, durées, pluriels, tendances, libellés métier (sans jargon). */
public final class Redaction {

    private Redaction() {
    }

    /** Écart relatif sous lequel deux valeurs sont jugées « stables ». */
    static final double ECART_STABLE = 0.02;

    private static final Map<String, String> CONTENUS = Map.of(
            "campagne-standard", "Campagne standard", "promo-ramadan", "Promotion Ramadan",
            "info-municipale", "Information municipale", "meteo-locale", "Météo locale",
            "evenement-culturel", "Événement culturel");

    private static final Map<String, String> PROBLEMES = Map.of(
            "ECRAN_ACTIF", "écran éteint", "BATTERIE_PCT", "batterie faible", "DEBIT_MBPS", "débit faible",
            "HORS_LIGNE", "Porteur injoignable", "TEMPERATURE_C", "température anormale",
            "CONSOMMATION_W", "consommation élevée", "UTILISATEURS_WIFI", "affluence Wi-Fi");

    private static final Map<String, String> GRAVITES = Map.of("CRITIQUE", "urgente", "MAJEURE", "importante",
            "MINEURE", "mineure");

    /** « 97,6 » (une décimale si besoin). */
    public static String nombre(Double x) {
        if (x == null) {
            return "—";
        }
        double r = Math.round(x * 10) / 10.0;
        return r == Math.rint(r) ? String.format(Locale.FRANCE, "%.0f", r) : String.format(Locale.FRANCE, "%.1f", r);
    }

    /** Un nombre de personnes se compte en entiers : la moyenne simultanée est arrondie (« 462 », pas « 462,1 »). */
    public static Double personnes(Double moyenne) {
        return moyenne == null ? null : (double) Math.round(moyenne);
    }

    public static String nombre(Double x, String unite) {
        return x == null ? "—" : nombre(x) + (unite.isEmpty() ? "" : " " + unite);
    }

    /** « 10 min », « 2 h 15 », « 3 jours ». */
    public static String duree(Duration d) {
        long minutes = Math.max(0, d.toMinutes());
        if (minutes < 1) {
            return "moins d'une minute";
        }
        if (minutes < 60) {
            return minutes + " min";
        }
        long heures = minutes / 60;
        if (heures < 48) {
            long reste = minutes % 60;
            return heures + " h" + (reste == 0 ? "" : " " + String.format("%02d", reste));
        }
        return (heures / 24) + " jours";
    }

    public static String depuis(Instant debut, Instant maintenant) {
        return debut == null ? "" : duree(Duration.between(debut, maintenant));
    }

    public static String pluriel(long n, String singulier, String pluriel) {
        return n + " " + (Math.abs(n) < 2 ? singulier : pluriel);
    }

    /** « A », « A et B », « A, B et C ». */
    public static String liste(List<String> elements) {
        if (elements.isEmpty()) {
            return "";
        }
        if (elements.size() == 1) {
            return elements.get(0);
        }
        return String.join(", ", elements.subList(0, elements.size() - 1)) + " et " + elements.get(elements.size() - 1);
    }

    public static String contenu(String id) {
        return id == null ? "—" : CONTENUS.getOrDefault(id, id);
    }

    /** Problème décrit simplement d'après la métrique d'une alerte. */
    public static String probleme(String metrique) {
        return PROBLEMES.getOrDefault(metrique, "anomalie");
    }

    public static String gravite(String severite) {
        return GRAVITES.getOrDefault(severite, "—");
    }

    public static String date(Instant t, ZoneId zone) {
        return t == null ? "—" : DateTimeFormatter.ofPattern("dd/MM HH:mm").format(t.atZone(zone));
    }

    public static String jour(Instant t, ZoneId zone) {
        return t == null ? "—" : DateTimeFormatter.ofPattern("dd/MM").format(t.atZone(zone));
    }

    public static Tendance tendance(Double valeur, Double precedent) {
        if (valeur == null || precedent == null) {
            return Tendance.INCONNUE;
        }
        double base = Math.max(Math.abs(precedent), 1e-9);
        double ecart = (valeur - precedent) / base;
        if (Math.abs(ecart) < ECART_STABLE || Math.abs(valeur - precedent) < 0.05) {
            return Tendance.STABLE;
        }
        return valeur > precedent ? Tendance.HAUSSE : Tendance.BAISSE;
    }

    /** « en hausse de 5 % par rapport à la période précédente », « stable », ou rien si on ne sait pas. */
    public static String evolution(Double valeur, Double precedent) {
        return switch (tendance(valeur, precedent)) {
            case HAUSSE, BAISSE -> {
                double pct = Math.abs(valeur - precedent) / Math.max(Math.abs(precedent), 1e-9) * 100;
                yield (valeur > precedent ? "en hausse" : "en baisse") + (pct >= 1000 ? "" : " de " + nombre(pct) + " %")
                        + " par rapport à la période précédente";
            }
            case STABLE -> "stable par rapport à la période précédente";
            case INCONNUE -> "";
        };
    }

    /**
     * Chiffre clé comparé à la période précédente et à un objectif.
     *
     * @param objectif null sans objectif ; atteint si la valeur est du bon côté (sens HAUSSE : ≥, sens BAISSE : ≤)
     */
    public static Chiffre chiffre(String cle, String libelle, Double valeur, String unite, Double precedent, Sens sens,
                                  Double objectif, String explication) {
        Double v = Point.arrondir(valeur);
        Double p = Point.arrondir(precedent);
        Boolean atteint = objectif == null || v == null ? null
                : sens == Sens.BAISSE ? v <= objectif : v >= objectif;
        String objectifTexte = objectif == null ? null
                : (sens == Sens.BAISSE ? "au plus " : "au moins ") + nombre(objectif, unite);
        return new Chiffre(cle, libelle, v, nombre(v, unite), unite, p, tendance(v, p), sens, objectif, objectifTexte,
                atteint, explication);
    }

    /** Chiffre instantané « n sur total » (sans comparaison), avec l'objectif exprimé en part du total. */
    public static Chiffre compte(String cle, String libelle, long n, long total, Sens sens, Double objectifPct,
                                 String explication) {
        Boolean atteint = objectifPct == null || total == 0 ? null
                : sens == Sens.BAISSE ? 100.0 * n / total <= objectifPct : 100.0 * n / total >= objectifPct;
        String objectifTexte = objectifPct == null ? null
                : objectifPct >= 100 ? "tous" : objectifPct <= 0 ? "aucun" : (sens == Sens.BAISSE ? "au plus " : "au moins ") + nombre(objectifPct) + " %";
        return new Chiffre(cle, libelle, (double) n, n + " sur " + total, "", null, Tendance.INCONNUE, sens, objectifPct,
                objectifTexte, atteint, explication);
    }

    public static Double moyenne(double somme, long n) {
        return n == 0 ? null : somme / n;
    }
}
