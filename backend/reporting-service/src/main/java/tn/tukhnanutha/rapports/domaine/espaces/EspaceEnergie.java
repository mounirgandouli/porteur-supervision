package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.CalculEnergie;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Espace;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.EtatPorteur;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.Releve;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Colonne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Detail;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Etat;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Graphique;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Ligne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Sens;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Tableau;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.nombre;

/** SPH_AIR et AXGEN « Mon énergie » : batteries, production, consommation, bilan, autonomie. */
final class EspaceEnergie {

    private EspaceEnergie() {
    }

    static EspaceDto construire(Contexte c) {
        List<EtatPorteur> suivis = c.suivis();
        List<EtatPorteur> actifs = c.enService();
        double seuil = c.reglages().batterieFaiblePct();
        List<EtatPorteur> faibles = actifs.stream().filter(p -> p.batteriePct() != null && p.batteriePct() < seuil)
                .sorted(Comparator.comparing(EtatPorteur::batteriePct)).toList();
        Set<String> codes = Commun.codes(actifs);
        List<Releve> releves = c.relevesDe(codes, c.releves());
        Double batterie = batterieMoyenne(releves);
        Double batterieAvant = batterieMoyenne(c.relevesDe(codes, c.relevesPrecedents()));
        Map<String, String> villes = actifs.stream().collect(Collectors.toMap(EtatPorteur::code, p -> c.ville(p.code())));
        List<Horaire> horaires = c.horairesDe(codes, c.horaires());
        CalculEnergie.Resultat energie = CalculEnergie.calculer(horaires, c.periode().tranches(), villes);
        CalculEnergie.Resultat avant = CalculEnergie.calculer(c.horairesDe(codes, c.horairesPrecedents()), List.of(), villes);
        Map<String, Double> autonomies = new LinkedHashMap<>();
        actifs.forEach(p -> autonomie(p, c).ifPresent(a -> autonomies.put(p.code(), a)));
        Double autonomieMoyenne = autonomies.isEmpty() ? null
                : autonomies.values().stream().mapToDouble(Double::doubleValue).average().orElse(0);

        List<Chiffre> chiffres = List.of(
                Redaction.chiffre("batterie", "Batterie moyenne", batterie, "%", batterieAvant, Sens.HAUSSE,
                        c.reglages().objectifBatteriePct(), "Charge moyenne des batteries sur la période"),
                Redaction.compte("faibles", "Porteurs en batterie faible", faibles.size(), actifs.size(), Sens.BAISSE, 0.0,
                        "Batterie sous " + nombre(seuil) + " % en ce moment"),
                Redaction.chiffre("bilan", "Bilan énergétique", energie.bilanKwh(), "kWh", avant.bilanKwh(), Sens.HAUSSE,
                        c.reglages().objectifBilanKwh(), "Énergie produite moins énergie consommée"),
                Redaction.chiffre("autonomie", "Autonomie moyenne", autonomieMoyenne, "h", null, Sens.HAUSSE, null,
                        "Temps de fonctionnement possible sur batterie, sans soleil ni vent"));

        List<String> synthese = new ArrayList<>();
        if (batterie != null) {
            synthese.add("La batterie moyenne de vos Porteurs est de " + nombre(batterie) + " %"
                    + (faibles.isEmpty() ? " et aucun n'est en batterie faible."
                    : " ; " + Redaction.pluriel(faibles.size(), "Porteur est", "Porteurs sont") + " en batterie faible ("
                    + faibles.get(0).code() + " à " + nombre(faibles.get(0).batteriePct()) + " %"
                    + (faibles.get(0).batterieFaibleDepuis() != null ? " depuis " + Redaction.depuis(faibles.get(0).batterieFaibleDepuis(), c.maintenant()) : "")
                    + ")."));
        } else {
            synthese.add("Aucune mesure de batterie sur la période.");
        }
        if (energie.productionKwh() != null) {
            synthese.add("Sur la période, vos Porteurs ont produit " + nombre(energie.productionKwh()) + " kWh (soleil "
                    + nombre(energie.solaireKwh()) + ", vent " + nombre(energie.eolienKwh()) + ") et consommé "
                    + nombre(energie.consommationKwh()) + " kWh : le bilan est "
                    + ((energie.bilanKwh() == null || energie.bilanKwh() >= 0) ? "positif (+" : "négatif (")
                    + nombre(energie.bilanKwh()) + " kWh).");
        }
        String gourmand = horaires.stream().collect(Collectors.groupingBy(Horaire::code,
                        Collectors.summingDouble(Horaire::consommationWh)))
                .entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        if (autonomieMoyenne != null) {
            synthese.add("Autonomie moyenne : " + nombre(autonomieMoyenne) + " h"
                    + (gourmand != null ? " ; le Porteur le plus gourmand est " + gourmand + " (" + c.ville(gourmand) + ")" : "") + ".");
        }

        List<String> aControler = new ArrayList<>(faibles.stream().map(EtatPorteur::code).toList());
        c.alertes().stream().filter(a -> "BATTERIE_PCT".equals(a.metrique())).map(Contexte.AlerteEspace::code)
                .filter(code -> !aControler.contains(code)).distinct().forEach(aControler::add);
        String recommandation;
        if (!aControler.isEmpty()) {
            recommandation = "Faire contrôler les batteries de " + Redaction.liste(aControler.stream().limit(4).toList())
                    + (aControler.size() > 4 ? " (et " + (aControler.size() - 4) + " autres)" : "")
                    + " : batterie faible ou alerte batterie sur la période.";
        } else if (energie.bilanKwh() != null && energie.bilanKwh() < c.reglages().objectifBilanKwh()) {
            recommandation = "Réduire la consommation (mode économie des écrans) là où le bilan est négatif.";
        } else {
            recommandation = "Aucune action nécessaire : la production couvre la consommation.";
        }

        var carte = Commun.carte(suivis.stream().map(p -> {
            if (p.enMaintenance()) {
                return Commun.point(p, Etat.INACTIF, "En maintenance");
            }
            Etat etat = p.batteriePct() == null ? Etat.INACTIF : p.batteriePct() < seuil ? Etat.PROBLEME
                    : p.batteriePct() < c.reglages().objectifBatteriePct() ? Etat.ATTENTION : Etat.OK;
            return Commun.point(p, etat, "Batterie " + nombre(p.batteriePct(), "%")
                    + (autonomies.containsKey(p.code()) ? " · " + nombre(autonomies.get(p.code()), "h") + " d'autonomie" : ""));
        }).toList());

        Map<String, double[]> parPorteur = new LinkedHashMap<>();
        horaires.forEach(h -> {
            double[] v = parPorteur.computeIfAbsent(h.code(), k -> new double[2]);
            v[0] += h.solaireWh() + h.eolienWh();
            v[1] += h.consommationWh();
        });
        List<Ligne> lignes = suivis.stream().map(p -> {
            double[] v = parPorteur.getOrDefault(p.code(), new double[2]);
            Etat etat = p.enMaintenance() ? Etat.INACTIF : p.batteriePct() == null ? Etat.INACTIF
                    : p.batteriePct() < seuil ? Etat.PROBLEME : p.batteriePct() < c.reglages().objectifBatteriePct() ? Etat.ATTENTION : Etat.OK;
            return new Ligne(p.code(), c.ville(p.code()), etat, Commun.valeurs(
                    "batterie", nombre(p.batteriePct(), "%"),
                    "autonomie", nombre(autonomies.get(p.code()), "h"),
                    "production", nombre(v[0] / 1000, "kWh"),
                    "consommation", nombre(v[1] / 1000, "kWh"),
                    "bilan", nombre((v[0] - v[1]) / 1000, "kWh")));
        }).toList();
        Tableau tableau = new Tableau(List.of(new Colonne("batterie", "Batterie"), new Colonne("autonomie", "Autonomie"),
                new Colonne("production", "Produit"), new Colonne("consommation", "Consommé"), new Colonne("bilan", "Bilan")), lignes);

        Map<String, List<Double>> parVille = new LinkedHashMap<>();
        parVille.put("Production", energie.parVille().stream().map(CalculEnergie.EnergieVille::productionKwh).toList());
        parVille.put("Consommation", energie.parVille().stream().map(CalculEnergie.EnergieVille::consommationKwh).toList());
        Map<String, java.util.function.Function<tn.tukhnanutha.rapports.domaine.Periode.Tranche, Double>> courbes = new LinkedHashMap<>();
        for (int i = 0; i < 3; i++) {
            int n = i;
            courbes.put(new String[]{"Soleil", "Vent", "Consommation"}[i], t -> energie.evolution().stream()
                    .filter(p -> p.libelle().equals(t.libelle())).findFirst()
                    .map(p -> n == 0 ? p.solaireKwh() : n == 1 ? p.eolienKwh() : p.consommationKwh()).orElse(null));
        }
        List<Graphique> graphiques = List.of(
                Commun.courbes("Énergie produite et consommée", "kWh", c.periode().tranches(), courbes),
                Commun.barres("Énergie par ville", "kWh", energie.parVille().stream().map(CalculEnergie.EnergieVille::ville).toList(), parVille),
                Commun.courbes("Batterie moyenne", "%", c.periode().tranches(), Map.of("Batterie", t -> batterieMoyenne(
                        releves.stream().filter(r -> !r.heure().isBefore(t.debut()) && r.heure().isBefore(t.fin())).toList()))));

        List<List<String>> gourmands = parPorteur.entrySet().stream()
                .sorted(Comparator.comparingDouble((Map.Entry<String, double[]> e) -> e.getValue()[1]).reversed()).limit(5)
                .map(e -> List.of(e.getKey(), c.ville(e.getKey()), nombre(e.getValue()[1] / 1000, "kWh")))
                .toList();
        List<List<String>> energieVilles = energie.parVille().stream()
                .map(v -> List.of(v.ville(), nombre(v.productionKwh(), "kWh"), nombre(v.consommationKwh(), "kWh"), nombre(v.bilanKwh(), "kWh")))
                .toList();
        List<Detail> details = List.of(
                new Detail("Porteurs les plus gourmands", List.of("Porteur", "Ville", "Consommé"), gourmands),
                new Detail("Énergie par ville", List.of("Ville", "Produit", "Consommé", "Bilan"), energieVilles),
                new Detail("Détail technique", List.of("Indicateur", "Valeur"), List.of(
                        List.of("Mesures en batterie faible", String.valueOf(releves.stream().mapToLong(Releve::mesuresBatterieFaible).sum())),
                        List.of("Seuil de batterie faible", nombre(seuil, "%")))));

        return new EspaceDto(c.filiale().name(), Espace.ENERGIE, Espace.ENERGIE.titre(), c.periode().libelle(),
                c.periode().debut(), c.periode().fin(), c.maintenant(), synthese, recommandation, chiffres, carte, tableau,
                graphiques, Commun.incidentsAlertes(c, "BATTERIE_PCT"::equals), details);
    }

    static Double batterieMoyenne(List<Releve> releves) {
        return Redaction.moyenne(releves.stream().mapToDouble(Releve::sommeBatterie).sum(),
                releves.stream().mapToLong(Releve::nbMesures).sum());
    }

    /** Heures de fonctionnement avec la charge restante, à la consommation actuelle. */
    static java.util.Optional<Double> autonomie(EtatPorteur p, Contexte c) {
        Double capacite = p.type() == null ? null : c.reglages().capacitesBatterieWh().get(p.type());
        if (capacite == null || p.batteriePct() == null || p.consommationW() == null || p.consommationW() <= 0) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(capacite * p.batteriePct() / 100.0 / p.consommationW());
    }

}
