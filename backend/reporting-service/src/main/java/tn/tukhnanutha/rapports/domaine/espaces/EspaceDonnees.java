package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.Espace;
import tn.tukhnanutha.rapports.domaine.Point;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.EtatPorteur;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.Releve;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Colonne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Detail;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Etat;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Graphique;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Incident;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Ligne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Sens;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Tableau;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.nombre;

/**
 * TDC « Mes données » : taux de réception des mesures (reçues ÷ attendues) par Porteur et par ville, trous de
 * données. Attendu = temps en service au parc ÷ intervalle d'envoi (5 s) ; un trou = une heure reçue à moins de 50 %.
 */
final class EspaceDonnees {

    private EspaceDonnees() {
    }

    static final double SEUIL_TROU = 0.5;

    /** Mesures reçues et attendues d'un Porteur. */
    record Compte(long recues, double attendues) {

        Double taux() {
            return attendues < 1 ? null : Math.min(100.0, 100.0 * recues / attendues);
        }

        Compte plus(Compte c) {
            return new Compte(recues + c.recues, attendues + c.attendues);
        }
    }

    /** Trou de données : heures consécutives reçues à moins de 50 %. */
    record Trou(String code, Instant debut, Instant fin, long recues, double attendues) {
    }

    static EspaceDto construire(Contexte c) {
        List<EtatPorteur> suivis = c.suivis();
        List<EtatPorteur> actifs = c.enService();
        Set<String> codes = Commun.codes(actifs);
        List<Releve> releves = c.relevesDe(codes, c.releves());
        List<Releve> precedents = c.relevesDe(codes, c.relevesPrecedents());

        Map<String, Compte> parPorteur = new TreeMap<>();
        Compte total = new Compte(0, 0);
        Compte avant = new Compte(0, 0);
        for (EtatPorteur p : actifs) {
            Compte k = compte(c, p.code(), releves, c.periode().debut(), c.periode().fin());
            parPorteur.put(p.code(), k);
            total = total.plus(k);
            avant = avant.plus(compte(c, p.code(), precedents, c.debutPrecedent(), c.finPrecedente()));
        }
        List<Trou> trous = trous(c, codes, releves);
        List<EtatPorteur> muets = actifs.stream().filter(c::injoignable).toList();
        long complets = parPorteur.values().stream()
                .filter(k -> k.taux() != null && k.taux() >= c.reglages().objectifDonneesPct()).count();

        List<Chiffre> chiffres = List.of(
                Redaction.chiffre("reception", "Données reçues", total.taux(), "%", avant.taux(), Sens.HAUSSE,
                        c.reglages().objectifDonneesPct(), "Mesures reçues par rapport aux mesures attendues"),
                Redaction.compte("complets", "Porteurs complets", complets, parPorteur.size(), Sens.HAUSSE,
                        c.reglages().objectifDonneesPct(), "Porteurs dont les données atteignent l'objectif"),
                Redaction.chiffre("trous", "Trous de données", (double) trous.size(), "", null, Sens.BAISSE, 0.0,
                        "Périodes d'au moins une heure où moins de la moitié des données sont arrivées"),
                Redaction.compte("muets", "Porteurs sans données en ce moment", muets.size(), actifs.size(), Sens.BAISSE,
                        0.0, "Porteurs dont plus aucune donnée n'arrive"));

        List<String> synthese = new ArrayList<>();
        if (total.taux() == null) {
            synthese.add("Aucune donnée attendue sur la période.");
        } else {
            String evolution = Redaction.evolution(Point.arrondir(total.taux()), Point.arrondir(avant.taux()));
            synthese.add("Vous avez reçu " + nombre(total.taux()) + " % des données attendues ("
                    + String.format("%,d", total.recues()).replace(',', ' ') + " mesures)"
                    + (evolution.isEmpty() ? "" : ", " + evolution) + ".");
        }
        parPorteur.entrySet().stream().filter(e -> e.getValue().taux() != null)
                .min(Comparator.comparing(e -> e.getValue().taux()))
                .filter(e -> e.getValue().taux() < c.reglages().objectifDonneesPct())
                .ifPresent(e -> synthese.add("Le Porteur le moins complet est " + e.getKey() + " (" + c.ville(e.getKey())
                        + ", " + nombre(e.getValue().taux()) + " %) ; " + Redaction.pluriel(trous.size(), "trou de données", "trous de données")
                        + " sur la période."));
        if (!muets.isEmpty()) {
            EtatPorteur p = muets.get(0);
            synthese.add("Plus aucune donnée n'arrive de " + p.code() + " depuis "
                    + Redaction.depuis(c.injoignableDepuis(p), c.maintenant()) + ", " + Commun.phraseIntervention(c, p.code()) + ".");
        }

        List<String> incomplets = parPorteur.entrySet().stream()
                .filter(e -> e.getValue().taux() != null && e.getValue().taux() < c.reglages().objectifDonneesPct())
                .sorted(Comparator.comparing(e -> e.getValue().taux())).map(Map.Entry::getKey).limit(3).toList();
        String recommandation = !muets.isEmpty()
                ? "Vérifier la transmission de " + Redaction.liste(muets.stream().map(EtatPorteur::code).limit(3).toList())
                + " : plus aucune donnée n'arrive."
                : !incomplets.isEmpty() ? "Compléter ou corriger les séries de " + Redaction.liste(incomplets)
                + " avant analyse : leurs données sont incomplètes."
                : "Aucune action nécessaire : les données sont complètes.";

        var carte = Commun.carte(suivis.stream().map(p -> {
            if (p.enMaintenance()) {
                return Commun.point(p, Etat.INACTIF, "En maintenance");
            }
            Compte k = parPorteur.get(p.code());
            Etat etat = etat(c, p, k);
            return Commun.point(p, etat, c.injoignable(p) ? "Aucune donnée depuis " + Redaction.depuis(c.injoignableDepuis(p), c.maintenant())
                    : "Données reçues : " + nombre(k == null ? null : k.taux(), "%"));
        }).toList());

        Map<String, Long> trousParPorteur = new HashMap<>();
        trous.forEach(t -> trousParPorteur.merge(t.code(), 1L, Long::sum));
        List<Ligne> lignes = suivis.stream().map(p -> {
            Compte k = parPorteur.get(p.code());
            return new Ligne(p.code(), c.ville(p.code()), p.enMaintenance() ? Etat.INACTIF : etat(c, p, k), Commun.valeurs(
                    "taux", k == null ? "—" : nombre(k.taux(), "%"),
                    "recues", k == null ? "—" : String.valueOf(k.recues()),
                    "attendues", k == null ? "—" : String.valueOf(Math.round(k.attendues())),
                    "trous", String.valueOf(trousParPorteur.getOrDefault(p.code(), 0L)),
                    "derniere", Redaction.date(p.derniereMesure(), c.zone())));
        }).toList();
        Tableau tableau = new Tableau(List.of(new Colonne("taux", "Données reçues"), new Colonne("recues", "Mesures reçues"),
                new Colonne("attendues", "Mesures attendues"), new Colonne("trous", "Trous"),
                new Colonne("derniere", "Dernière donnée")), lignes);

        Map<String, Compte> parVille = new TreeMap<>();
        parPorteur.forEach((code, k) -> parVille.merge(c.ville(code), k, Compte::plus));
        Map<String, List<Double>> villes = new LinkedHashMap<>();
        villes.put("Données reçues", parVille.values().stream().map(Compte::taux).toList());
        List<Graphique> graphiques = List.of(
                Commun.courbes("Données reçues", "%", c.periode().tranches(), Map.of("Reçues", t -> {
                    Compte k = new Compte(0, 0);
                    for (String code : codes) {
                        k = k.plus(compte(c, code, releves, t.debut(), t.fin()));
                    }
                    return k.taux();
                })),
                Commun.barres("Données reçues par ville", "%", new ArrayList<>(parVille.keySet()), villes));

        List<Incident> incidents = trous.stream().sorted(Comparator.comparing(Trou::debut).reversed())
                .limit(Commun.INCIDENTS_MAX)
                .map(t -> new Incident(t.debut(), t.fin(), t.code(), c.ville(t.code()),
                        "Trou de données (" + nombre(t.attendues() < 1 ? null : 100.0 * t.recues() / t.attendues()) + " % reçues)",
                        "importante", Redaction.duree(Duration.between(t.debut(), t.fin())),
                        t.fin().isBefore(c.maintenant().truncatedTo(ChronoUnit.HOURS)) ? "terminé" : "en cours"))
                .toList();

        List<Detail> details = List.of(
                new Detail("Complétude par ville", List.of("Ville", "Reçues", "Attendues", "Taux"), parVille.entrySet().stream()
                        .map(e -> List.of(e.getKey(), String.valueOf(e.getValue().recues()),
                                String.valueOf(Math.round(e.getValue().attendues())), nombre(e.getValue().taux(), "%"))).toList()),
                new Detail("Trous de données", List.of("Porteur", "Ville", "Début", "Fin", "Reçues", "Attendues"), trous.stream()
                        .map(t -> List.of(t.code(), c.ville(t.code()), Redaction.date(t.debut(), c.zone()),
                                Redaction.date(t.fin(), c.zone()), String.valueOf(t.recues()), String.valueOf(Math.round(t.attendues()))))
                        .toList()),
                new Detail("Méthode", List.of("Paramètre", "Valeur"), List.of(
                        List.of("Intervalle d'envoi attendu", c.reglages().intervalleAttendu().toSeconds() + " s"),
                        List.of("Temps compté", "temps en service au parc (maintenance exclue)"),
                        List.of("Trou de données", "heure reçue à moins de " + nombre(SEUIL_TROU * 100) + " %"))));

        return new EspaceDto(c.filiale().name(), Espace.DONNEES, Espace.DONNEES.titre(), c.periode().libelle(),
                c.periode().debut(), c.periode().fin(), c.maintenant(), synthese, recommandation, chiffres, carte, tableau,
                graphiques, incidents, details);
    }

    private static Etat etat(Contexte c, EtatPorteur p, Compte k) {
        if (c.injoignable(p)) {
            return Etat.PROBLEME;
        }
        return k == null || k.taux() == null || k.taux() >= c.reglages().objectifDonneesPct() ? Etat.OK : Etat.ATTENTION;
    }

    /** Mesures reçues (relevés horaires) et attendues (temps en service au parc ÷ intervalle) dans [debut, fin[. */
    static Compte compte(Contexte c, String code, List<Releve> releves, Instant debut, Instant fin) {
        Instant borne = fin.isAfter(c.maintenant()) ? c.maintenant() : fin;
        if (!debut.isBefore(borne)) {
            return new Compte(0, 0);
        }
        long recues = releves.stream().filter(r -> r.code().equals(code) && !r.heure().isBefore(debut.truncatedTo(ChronoUnit.HOURS))
                && r.heure().isBefore(borne)).mapToLong(Releve::nbMesures).sum();
        double attendues = c.disponibilite(code, debut, borne).total() / (double) c.reglages().intervalleAttendu().toMillis();
        return new Compte(recues, attendues);
    }

    /** Heures (au moins à moitié en service) reçues à moins de 50 %, regroupées quand elles se suivent. */
    static List<Trou> trous(Contexte c, Set<String> codes, List<Releve> releves) {
        Map<String, Map<Instant, Long>> recues = new HashMap<>();
        releves.forEach(r -> recues.computeIfAbsent(r.code(), k -> new HashMap<>()).merge(r.heure(), r.nbMesures(), Long::sum));
        double parHeure = 3_600_000.0 / c.reglages().intervalleAttendu().toMillis();
        Instant fin = c.periode().fin().isAfter(c.maintenant()) ? c.maintenant() : c.periode().fin();
        List<Trou> trous = new ArrayList<>();
        for (String code : codes.stream().sorted().toList()) {
            Trou courant = null;
            for (Instant h = c.periode().debut().truncatedTo(ChronoUnit.HOURS); h.isBefore(fin); h = h.plus(1, ChronoUnit.HOURS)) {
                Instant hFin = h.plus(1, ChronoUnit.HOURS).isAfter(fin) ? fin : h.plus(1, ChronoUnit.HOURS);
                double attendues = c.disponibilite(code, h, hFin).total() / (double) c.reglages().intervalleAttendu().toMillis();
                long n = recues.getOrDefault(code, Map.of()).getOrDefault(h, 0L);
                boolean trou = attendues >= parHeure / 2 && n < SEUIL_TROU * attendues;
                if (trou) {
                    courant = courant == null ? new Trou(code, h, hFin, n, attendues)
                            : new Trou(code, courant.debut(), hFin, courant.recues() + n, courant.attendues() + attendues);
                } else if (courant != null) {
                    trous.add(courant);
                    courant = null;
                }
            }
            if (courant != null) {
                trous.add(courant);
            }
        }
        return trous;
    }
}
