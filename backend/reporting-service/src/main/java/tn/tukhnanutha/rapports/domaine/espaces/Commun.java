package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.Periode.Tranche;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.AlerteEspace;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.EtatPorteur;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Etat;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Graphique;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Incident;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.PointCarte;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Serie;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.TypeGraphique;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Briques communes aux espaces : incidents, carte, graphiques, phrases sur les interventions. */
final class Commun {

    private Commun() {
    }

    static final int INCIDENTS_MAX = 50;

    static Set<String> codes(List<EtatPorteur> porteurs) {
        return porteurs.stream().map(EtatPorteur::code).collect(Collectors.toSet());
    }

    /** Point de carte, ou null si la position du Porteur n'est pas encore connue. */
    static PointCarte point(EtatPorteur p, Etat etat, String libelle) {
        if (p.latitude() == null || p.longitude() == null) {
            return null;
        }
        return new PointCarte(p.code(), p.ville(), p.latitude(), p.longitude(), etat, libelle);
    }

    static List<PointCarte> carte(List<PointCarte> points) {
        return points.stream().filter(Objects::nonNull).toList();
    }

    /** « une intervention est planifiée » / « en cours » / « aucune intervention n'est prévue ». */
    static String phraseIntervention(Contexte c, String code) {
        return c.interventionOuverte(code)
                .map(i -> "EN_COURS".equals(i.statut()) ? "une intervention est en cours"
                        : "une intervention est planifiée" + (i.technicienNom() != null ? " (" + i.technicienNom() + ")" : ""))
                .orElse("aucune intervention n'est encore prévue");
    }

    /** Alertes de la période (métriques choisies) racontées simplement, les plus récentes d'abord. */
    static List<Incident> incidentsAlertes(Contexte c, Predicate<String> metriques) {
        return c.alertes().stream()
                .filter(a -> metriques.test(a.metrique()))
                .sorted(Comparator.comparing(AlerteEspace::ouverteAt).reversed())
                .limit(INCIDENTS_MAX)
                .map(a -> incident(c, a))
                .toList();
    }

    static Incident incident(Contexte c, AlerteEspace a) {
        String description = majuscule(Redaction.probleme(a.metrique()));
        String duree = a.resolueAt() != null ? Redaction.duree(Duration.between(a.ouverteAt(), a.resolueAt()))
                : "depuis " + Redaction.depuis(a.ouverteAt(), c.maintenant());
        String etat = a.active() ? ("ACQUITTEE".equals(a.statut()) ? "pris en charge" : "en attente") : "résolu";
        return new Incident(a.ouverteAt(), a.resolueAt(), a.code(), c.ville(a.code()), description,
                Redaction.gravite(a.severite()), duree, etat);
    }

    /** Courbe(s) sur les tranches de la période (heures pour « aujourd'hui », jours sinon). */
    static Graphique courbes(String titre, String unite, List<Tranche> tranches, Map<String, Function<Tranche, Double>> series) {
        List<Serie> s = new ArrayList<>();
        series.forEach((nom, f) -> s.add(new Serie(nom, tranches.stream().map(f).map(Commun::arrondi).toList())));
        return new Graphique(titre, TypeGraphique.COURBES, unite, tranches.stream().map(Tranche::libelle).toList(), s);
    }

    /** Barres par catégorie (ville, heure…), une ou plusieurs séries. */
    static Graphique barres(String titre, String unite, List<String> categories, Map<String, List<Double>> series) {
        List<Serie> s = new ArrayList<>();
        series.forEach((nom, v) -> s.add(new Serie(nom, v.stream().map(Commun::arrondi).toList())));
        return new Graphique(titre, TypeGraphique.BARRES, unite, categories, s);
    }

    static <T> Map<String, List<T>> parVille(List<T> elements, Function<T, String> code, Contexte c) {
        Map<String, List<T>> m = new java.util.TreeMap<>();
        elements.forEach(e -> m.computeIfAbsent(c.ville(code.apply(e)), k -> new ArrayList<>()).add(e));
        return m;
    }

    static Map<String, String> valeurs(String... clesValeurs) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < clesValeurs.length; i += 2) {
            m.put(clesValeurs[i], clesValeurs[i + 1]);
        }
        return m;
    }

    static String majuscule(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static Double arrondi(Double x) {
        return x == null ? null : Math.round(x * 10) / 10.0;
    }
}
