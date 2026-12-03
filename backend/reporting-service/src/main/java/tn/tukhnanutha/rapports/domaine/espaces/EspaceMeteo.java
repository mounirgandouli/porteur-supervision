package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.Espace;
import tn.tukhnanutha.rapports.domaine.Periode.Tranche;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.nombre;

/** ANEO « Ma météo » : capteurs actifs, température, humidité et vent par ville, jours extrêmes. */
final class EspaceMeteo {

    private EspaceMeteo() {
    }

    /** Relevés d'une journée (fuseau des rapports), tous Porteurs confondus. */
    record Jour(LocalDate jour, Double temperatureMax, String villeMax, Double temperatureMin, String villeMin,
                double ventMax, String villeVent) {
    }

    static EspaceDto construire(Contexte c) {
        List<EtatPorteur> suivis = c.suivis();
        List<EtatPorteur> actifs = c.enService();
        List<EtatPorteur> enPanne = actifs.stream().filter(c::injoignable)
                .sorted(Comparator.comparing(c::injoignableDepuis, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
        long capteurs = actifs.size() - enPanne.size();
        Set<String> codes = Commun.codes(actifs);
        List<Releve> releves = c.relevesDe(codes, c.releves());
        List<Releve> precedents = c.relevesDe(codes, c.relevesPrecedents());

        List<Chiffre> chiffres = List.of(
                Redaction.compte("capteurs", "Capteurs actifs", capteurs, actifs.size(), Sens.HAUSSE,
                        c.reglages().objectifCapteursPct(), "Capteurs météo qui envoient leurs relevés en ce moment"),
                Redaction.chiffre("temperature", "Température moyenne", moyenne(releves, Releve::sommeTemperature), "°C",
                        moyenne(precedents, Releve::sommeTemperature), Sens.NEUTRE, null, "Moyenne de tous les relevés de la période"),
                Redaction.chiffre("humidite", "Humidité moyenne", moyenne(releves, Releve::sommeHumidite), "%",
                        moyenne(precedents, Releve::sommeHumidite), Sens.NEUTRE, null, "Humidité de l'air, en moyenne"),
                Redaction.chiffre("vent", "Vent moyen", moyenne(releves, Releve::sommeVent), "km/h",
                        moyenne(precedents, Releve::sommeVent), Sens.NEUTRE, null, "Vitesse moyenne du vent"));

        Map<String, List<Releve>> parVille = Commun.parVille(releves, Releve::code, c);
        List<String> synthese = new ArrayList<>();
        synthese.add(actifs.isEmpty() ? "Aucun capteur n'est en service."
                : enPanne.isEmpty() ? "Vos " + actifs.size() + " capteurs envoient leurs relevés."
                : capteurs + " capteurs sur " + actifs.size() + " envoient leurs relevés ; " + enPanne.get(0).code() + " ("
                + c.ville(enPanne.get(0).code()) + ") est muet depuis "
                + Redaction.depuis(c.injoignableDepuis(enPanne.get(0)), c.maintenant()) + ", "
                + Commun.phraseIntervention(c, enPanne.get(0).code()) + ".");
        Double temperature = moyenne(releves, Releve::sommeTemperature);
        if (temperature != null) {
            Double min = releves.stream().map(Releve::minTemperature).filter(Objects::nonNull).min(Double::compare).orElse(null);
            Double max = releves.stream().map(Releve::maxTemperature).filter(Objects::nonNull).max(Double::compare).orElse(null);
            String chaude = parVille.entrySet().stream().filter(e -> moyenne(e.getValue(), Releve::sommeTemperature) != null)
                    .max(Comparator.comparing(e -> moyenne(e.getValue(), Releve::sommeTemperature)))
                    .map(Map.Entry::getKey).orElse(null);
            synthese.add("Il a fait en moyenne " + nombre(temperature) + " °C sur la période (de " + nombre(min) + " à "
                    + nombre(max) + " °C)" + (chaude != null ? ", la ville la plus chaude étant " + chaude : "") + ".");
        }
        List<Jour> jours = jours(releves, c);
        jours.stream().max(Comparator.comparingDouble(Jour::ventMax)).filter(j -> j.ventMax() > 0)
                .ifPresent(j -> synthese.add("Le vent le plus fort a soufflé à " + nombre(j.ventMax()) + " km/h à "
                        + j.villeVent() + " le " + j.jour().getDayOfMonth() + "/" + String.format("%02d", j.jour().getMonthValue()) + "."));

        long alertesTemperature = c.alertes().stream().filter(a -> "TEMPERATURE_C".equals(a.metrique())).count();
        List<EtatPorteur> sansIntervention = enPanne.stream().filter(p -> c.interventionOuverte(p.code()).isEmpty()).toList();
        String recommandation;
        if (!sansIntervention.isEmpty()) {
            recommandation = "Faire vérifier les capteurs de " + Redaction.liste(sansIntervention.stream()
                    .map(EtatPorteur::code).limit(3).toList()) + " : ils n'envoient plus de relevés.";
        } else if (alertesTemperature > 0) {
            recommandation = "Contrôler la ventilation des Porteurs en surchauffe ("
                    + Redaction.pluriel(alertesTemperature, "alerte température", "alertes température") + " sur la période).";
        } else {
            recommandation = "Aucune action nécessaire : tous les capteurs fonctionnent.";
        }

        var carte = Commun.carte(suivis.stream().map(p -> {
            if (p.enMaintenance()) {
                return Commun.point(p, Etat.INACTIF, "En maintenance");
            }
            if (c.injoignable(p)) {
                return Commun.point(p, Etat.PROBLEME, "Capteur muet depuis " + Redaction.depuis(c.injoignableDepuis(p), c.maintenant()));
            }
            boolean alerte = c.alertesActives().stream().anyMatch(a -> a.code().equals(p.code()) && "TEMPERATURE_C".equals(a.metrique()));
            return Commun.point(p, alerte ? Etat.ATTENTION : Etat.OK, nombre(p.temperatureC(), "°C") + " · "
                    + nombre(p.humiditePct(), "%") + " · vent " + nombre(p.ventKmh(), "km/h"));
        }).toList());

        List<Ligne> lignes = suivis.stream().map(p -> {
            boolean muet = c.injoignable(p);
            Etat etat = p.enMaintenance() ? Etat.INACTIF : muet ? Etat.PROBLEME : Etat.OK;
            return new Ligne(p.code(), c.ville(p.code()), etat, Commun.valeurs(
                    "capteur", p.enMaintenance() ? "En maintenance" : muet ? "Muet depuis "
                            + Redaction.depuis(c.injoignableDepuis(p), c.maintenant()) : "Actif",
                    "temperature", muet ? "—" : nombre(p.temperatureC(), "°C"),
                    "humidite", muet ? "—" : nombre(p.humiditePct(), "%"),
                    "vent", muet ? "—" : nombre(p.ventKmh(), "km/h")));
        }).toList();
        Tableau tableau = new Tableau(List.of(new Colonne("capteur", "Capteur"), new Colonne("temperature", "Température"),
                new Colonne("humidite", "Humidité"), new Colonne("vent", "Vent")), lignes);

        Map<String, Function<Tranche, Double>> temperatures = new LinkedHashMap<>();
        temperatures.put("Moyenne", t -> moyenne(dans(releves, t), Releve::sommeTemperature));
        temperatures.put("Minimum", t -> dans(releves, t).stream().map(Releve::minTemperature).filter(Objects::nonNull).min(Double::compare).orElse(null));
        temperatures.put("Maximum", t -> dans(releves, t).stream().map(Releve::maxTemperature).filter(Objects::nonNull).max(Double::compare).orElse(null));
        Map<String, List<Double>> villes = new LinkedHashMap<>();
        villes.put("Température (°C)", parVille.values().stream().map(r -> moyenne(r, Releve::sommeTemperature)).toList());
        villes.put("Humidité (%)", parVille.values().stream().map(r -> moyenne(r, Releve::sommeHumidite)).toList());
        villes.put("Vent (km/h)", parVille.values().stream().map(r -> moyenne(r, Releve::sommeVent)).toList());
        List<Graphique> graphiques = List.of(
                Commun.courbes("Température", "°C", c.periode().tranches(), temperatures),
                Commun.barres("Relevés moyens par ville", "", new ArrayList<>(parVille.keySet()), villes));

        List<Incident> incidents = new ArrayList<>(EspaceReseau.coupures(c, codes).stream()
                .sorted(Comparator.comparing(EspaceReseau.Coupure::debut).reversed()).limit(Commun.INCIDENTS_MAX)
                .map(k -> new Incident(k.debut(), k.fin(), k.code(), c.ville(k.code()), "Capteur muet", "importante",
                        Redaction.duree(Duration.between(k.debut(), k.fin() == null ? c.maintenant() : k.fin())),
                        k.fin() == null ? "en cours" : "terminé"))
                .toList());
        incidents.addAll(0, Commun.incidentsAlertes(c, "TEMPERATURE_C"::equals));

        List<List<String>> parVilleDetail = parVille.entrySet().stream().map(e -> List.of(e.getKey(),
                nombre(moyenne(e.getValue(), Releve::sommeTemperature), "°C"),
                nombre(e.getValue().stream().map(Releve::minTemperature).filter(Objects::nonNull).min(Double::compare).orElse(null), "°C"),
                nombre(e.getValue().stream().map(Releve::maxTemperature).filter(Objects::nonNull).max(Double::compare).orElse(null), "°C"),
                nombre(moyenne(e.getValue(), Releve::sommeHumidite), "%"),
                nombre(moyenne(e.getValue(), Releve::sommeVent), "km/h"),
                nombre(e.getValue().stream().mapToDouble(Releve::maxVent).max().orElse(0), "km/h"))).toList();
        List<List<String>> extremes = new ArrayList<>();
        jours.stream().filter(j -> j.temperatureMax() != null).max(Comparator.comparing(Jour::temperatureMax))
                .ifPresent(j -> extremes.add(List.of("Jour le plus chaud", j.jour().toString(), nombre(j.temperatureMax(), "°C"), j.villeMax())));
        jours.stream().filter(j -> j.temperatureMin() != null).min(Comparator.comparing(Jour::temperatureMin))
                .ifPresent(j -> extremes.add(List.of("Jour le plus froid", j.jour().toString(), nombre(j.temperatureMin(), "°C"), j.villeMin())));
        jours.stream().max(Comparator.comparingDouble(Jour::ventMax)).filter(j -> j.ventMax() > 0)
                .ifPresent(j -> extremes.add(List.of("Jour le plus venteux", j.jour().toString(), nombre(j.ventMax(), "km/h"), j.villeVent())));
        List<Detail> details = List.of(
                new Detail("Relevés par ville", List.of("Ville", "Température moyenne", "Minimum", "Maximum", "Humidité",
                        "Vent moyen", "Rafale max"), parVilleDetail),
                new Detail("Jours extrêmes", List.of("", "Jour", "Valeur", "Ville"), extremes),
                new Detail("Capteurs en panne", List.of("Porteur", "Ville", "Muet depuis"), enPanne.stream()
                        .map(p -> List.of(p.code(), c.ville(p.code()), Redaction.date(c.injoignableDepuis(p), c.zone()))).toList()));

        return new EspaceDto(c.filiale().name(), Espace.METEO, Espace.METEO.titre(), c.periode().libelle(),
                c.periode().debut(), c.periode().fin(), c.maintenant(), synthese, recommandation, chiffres, carte, tableau,
                graphiques, incidents, details);
    }

    static Double moyenne(List<Releve> releves, ToDoubleFunction<Releve> somme) {
        return Redaction.moyenne(releves.stream().mapToDouble(somme).sum(), releves.stream().mapToLong(Releve::nbMesures).sum());
    }

    private static List<Releve> dans(List<Releve> releves, Tranche t) {
        return releves.stream().filter(r -> !r.heure().isBefore(t.debut()) && r.heure().isBefore(t.fin())).toList();
    }

    static List<Jour> jours(List<Releve> releves, Contexte c) {
        Map<LocalDate, List<Releve>> parJour = new TreeMap<>();
        releves.forEach(r -> parJour.computeIfAbsent(r.heure().atZone(c.zone()).toLocalDate(), k -> new ArrayList<>()).add(r));
        return parJour.entrySet().stream().map(e -> {
            Releve chaud = e.getValue().stream().filter(r -> r.maxTemperature() != null)
                    .max(Comparator.comparing(Releve::maxTemperature)).orElse(null);
            Releve froid = e.getValue().stream().filter(r -> r.minTemperature() != null)
                    .min(Comparator.comparing(Releve::minTemperature)).orElse(null);
            Releve vent = e.getValue().stream().max(Comparator.comparingDouble(Releve::maxVent)).orElse(null);
            return new Jour(e.getKey(), chaud == null ? null : chaud.maxTemperature(), chaud == null ? null : c.ville(chaud.code()),
                    froid == null ? null : froid.minTemperature(), froid == null ? null : c.ville(froid.code()),
                    vent == null ? 0 : vent.maxVent(), vent == null ? null : c.ville(vent.code()));
        }).toList();
    }
}
