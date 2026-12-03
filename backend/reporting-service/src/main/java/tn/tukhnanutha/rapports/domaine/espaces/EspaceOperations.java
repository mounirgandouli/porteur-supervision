package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.CalculCommandes;
import tn.tukhnanutha.rapports.domaine.CalculInterventions;
import tn.tukhnanutha.rapports.domaine.Donnees.InterventionInfo;
import tn.tukhnanutha.rapports.domaine.Espace;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.AlerteEspace;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Colonne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Detail;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Etat;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Graphique;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Ligne;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Sens;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Tableau;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.nombre;

/**
 * TPOT « Mes opérations » (chef des opérateurs) : toutes les alertes en lecture, délais d'acquittement et de
 * résolution, alertes non traitées depuis plus de 15 min, réussite des commandes, interventions par technicien.
 */
final class EspaceOperations {

    private EspaceOperations() {
    }

    /** Une alerte OUVERTE (pas encore acquittée) depuis plus longtemps est « non traitée ». */
    static final Duration NON_TRAITEE = Duration.ofMinutes(15);

    static EspaceDto construire(Contexte c) {
        List<AlerteEspace> nonTraitees = nonTraitees(c);
        Double acquittement = delaiMoyen(c.alertes(), AlerteEspace::acquitteeAt);
        Double acquittementAvant = delaiMoyen(c.alertesPrecedentes(), AlerteEspace::acquitteeAt);
        Double resolution = delaiMoyen(c.alertes(), AlerteEspace::resolueAt);
        Double resolutionAvant = delaiMoyen(c.alertesPrecedentes(), AlerteEspace::resolueAt);
        CalculCommandes.Resultat commandes = CalculCommandes.calculer(c.commandes());
        CalculCommandes.Resultat commandesAvant = CalculCommandes.calculer(c.commandesPrecedentes());
        CalculInterventions.Resultat interventions = CalculInterventions.calculer(c.interventions());
        long enCours = c.interventionsOuvertes().stream().filter(i -> "EN_COURS".equals(i.statut())).count();
        long planifiees = c.interventionsOuvertes().size() - enCours;

        List<Chiffre> chiffres = List.of(
                Redaction.compte("non-traitees", "Alertes en attente depuis plus de 15 min", nonTraitees.size(),
                        c.alertesActives().size(), Sens.BAISSE, 0.0, "Alertes ouvertes que personne n'a encore prises en charge"),
                Redaction.chiffre("acquittement", "Délai moyen de prise en charge", acquittement, "min", acquittementAvant,
                        Sens.BAISSE, c.reglages().objectifAcquittementMin(), "Temps entre l'apparition d'une alerte et sa prise en charge"),
                Redaction.chiffre("resolution", "Délai moyen de résolution", resolution, "min", resolutionAvant, Sens.BAISSE,
                        null, "Temps entre l'apparition d'une alerte et sa résolution"),
                Redaction.chiffre("commandes", "Commandes à distance réussies", commandes.tauxReussite(), "%",
                        commandesAvant.tauxReussite(), Sens.HAUSSE, c.reglages().objectifCommandesPct(),
                        "Part des commandes à distance exécutées avec succès"));

        List<String> synthese = new ArrayList<>();
        synthese.add(c.alertesActives().isEmpty() ? "Aucune alerte en cours."
                : Redaction.pluriel(c.alertesActives().size(), "alerte est en cours", "alertes sont en cours")
                + (nonTraitees.isEmpty() ? ", toutes prises en charge ou récentes."
                : ", dont " + nonTraitees.size() + " en attente depuis plus de 15 min (la plus ancienne : "
                + nonTraitees.get(0).code() + ", " + Redaction.probleme(nonTraitees.get(0).metrique()) + " depuis "
                + Redaction.depuis(nonTraitees.get(0).ouverteAt(), c.maintenant()) + ")."));
        if (acquittement != null) {
            synthese.add("Sur la période, les alertes ont été prises en charge en " + nombre(acquittement) + " min en moyenne"
                    + (resolution != null ? " et résolues en " + nombre(resolution) + " min" : "")
                    + " (" + Redaction.pluriel(c.alertes().size(), "alerte", "alertes") + ").");
        }
        synthese.add((commandes.tauxReussite() == null ? "Aucune commande à distance terminée"
                : nombre(commandes.tauxReussite()) + " % des commandes à distance ont réussi")
                + " ; " + Redaction.pluriel(enCours, "intervention est en cours", "interventions sont en cours")
                + " et " + Redaction.pluriel(planifiees, "planifiée", "planifiées") + ".");

        String recommandation;
        if (!nonTraitees.isEmpty()) {
            recommandation = "Prendre en charge les " + Redaction.pluriel(nonTraitees.size(), "alerte", "alertes")
                    + " en attente, à commencer par " + nonTraitees.get(0).code() + ".";
        } else if (acquittement != null && acquittement > c.reglages().objectifAcquittementMin()) {
            recommandation = "Renforcer la permanence des opérateurs : la prise en charge dépasse "
                    + nombre(c.reglages().objectifAcquittementMin()) + " min en moyenne.";
        } else if (commandes.tauxReussite() != null && commandes.tauxReussite() < c.reglages().objectifCommandesPct()) {
            recommandation = "Analyser les commandes à distance en échec : le taux de réussite est sous l'objectif.";
        } else {
            recommandation = "Aucune action nécessaire : les opérations tiennent les objectifs.";
        }

        var carte = Commun.carte(c.suivis().stream().map(p -> {
            if (p.enMaintenance()) {
                return Commun.point(p, Etat.INACTIF, "En maintenance");
            }
            List<AlerteEspace> siennes = alertesDe(c, p.code());
            if (siennes.stream().anyMatch(a -> nonTraitees.contains(a) || "CRITIQUE".equals(a.severite()))) {
                return Commun.point(p, Etat.PROBLEME, libelleAlertes(siennes));
            }
            return Commun.point(p, siennes.isEmpty() ? Etat.OK : Etat.ATTENTION,
                    siennes.isEmpty() ? "Aucune alerte" : libelleAlertes(siennes));
        }).toList());

        List<Ligne> lignes = c.suivis().stream().map(p -> {
            List<AlerteEspace> siennes = alertesDe(c, p.code());
            Etat etat = p.enMaintenance() ? Etat.INACTIF
                    : siennes.stream().anyMatch(a -> nonTraitees.contains(a) || "CRITIQUE".equals(a.severite())) ? Etat.PROBLEME
                    : siennes.isEmpty() ? Etat.OK : Etat.ATTENTION;
            return new Ligne(p.code(), c.ville(p.code()), etat, Commun.valeurs(
                    "etat", p.enMaintenance() ? "En maintenance" : c.injoignable(p) ? "Sans nouvelles" : "En service",
                    "alertes", siennes.isEmpty() ? "Aucune" : libelleAlertes(siennes),
                    "attente", siennes.stream().filter(nonTraitees::contains).findFirst()
                            .map(a -> Redaction.depuis(a.ouverteAt(), c.maintenant())).orElse("—"),
                    "intervention", c.interventionOuverte(p.code()).map(EspaceOperations::libelleIntervention).orElse("—")));
        }).toList();
        Tableau tableau = new Tableau(List.of(new Colonne("etat", "État"), new Colonne("alertes", "Alertes en cours"),
                new Colonne("attente", "En attente depuis"), new Colonne("intervention", "Intervention")), lignes);

        Map<String, Function<tn.tukhnanutha.rapports.domaine.Periode.Tranche, Double>> parTranche = new LinkedHashMap<>();
        parTranche.put("Alertes", t -> (double) c.alertes().stream()
                .filter(a -> !a.ouverteAt().isBefore(t.debut()) && a.ouverteAt().isBefore(t.fin())).count());
        Map<String, List<Double>> techniciens = new LinkedHashMap<>();
        techniciens.put("Terminées", interventions.parTechnicien().stream().map(x -> (double) x.terminees()).toList());
        techniciens.put("Autres", interventions.parTechnicien().stream().map(x -> (double) (x.total() - x.terminees())).toList());
        Map<String, List<Double>> commandesParType = new LinkedHashMap<>();
        commandesParType.put("Réussies", commandes.parType().stream().map(x -> (double) x.executees()).toList());
        commandesParType.put("Échouées ou sans réponse", commandes.parType().stream().map(x -> (double) (x.echouees() + x.expirees())).toList());
        List<Graphique> graphiques = List.of(
                Commun.courbes("Alertes apparues", "alertes", c.periode().tranches(), parTranche),
                Commun.barres("Interventions par technicien", "interventions",
                        interventions.parTechnicien().stream().map(x -> x.nom() != null ? x.nom() : x.technicien()).toList(), techniciens),
                Commun.barres("Commandes à distance", "commandes",
                        commandes.parType().stream().map(x -> libelleCommande(x.type())).toList(), commandesParType));

        List<List<String>> parTechnicien = interventions.parTechnicien().stream().map(x -> List.of(
                x.nom() != null ? x.nom() : x.technicien(), String.valueOf(x.total()), String.valueOf(x.terminees()),
                nombre(x.delaiMoyenResolutionH(), "h"))).toList();
        List<List<String>> ouvertes = c.interventionsOuvertes().stream()
                .sorted(Comparator.comparing(InterventionInfo::creeLe))
                .map(i -> List.of("#" + i.id(), i.code(), c.ville(i.code()), libelleIntervention(i),
                        Redaction.date(i.creeLe(), c.zone()))).toList();
        List<Detail> details = List.of(
                new Detail("Interventions par technicien", List.of("Technicien", "Interventions", "Terminées", "Délai moyen"), parTechnicien),
                new Detail("Interventions ouvertes", List.of("N°", "Porteur", "Ville", "État", "Créée le"), ouvertes),
                new Detail("Commandes à distance par type", List.of("Commande", "Envoyées", "Réussies", "Échouées", "Sans réponse"),
                        commandes.parType().stream().map(x -> List.of(libelleCommande(x.type()), String.valueOf(x.total()),
                                String.valueOf(x.executees()), String.valueOf(x.echouees()), String.valueOf(x.expirees()))).toList()),
                new Detail("Alertes par gravité", List.of("Gravité", "Alertes"), List.of("CRITIQUE", "MAJEURE", "MINEURE").stream()
                        .map(s -> List.of(Commun.majuscule(Redaction.gravite(s)),
                                String.valueOf(c.alertes().stream().filter(a -> s.equals(a.severite())).count()))).toList()));

        return new EspaceDto(c.filiale().name(), Espace.OPERATIONS, Espace.OPERATIONS.titre(), c.periode().libelle(),
                c.periode().debut(), c.periode().fin(), c.maintenant(), synthese, recommandation, chiffres, carte, tableau,
                graphiques, Commun.incidentsAlertes(c, m -> true), details);
    }

    /** Alertes OUVERTES depuis plus de 15 min, les plus anciennes d'abord. */
    static List<AlerteEspace> nonTraitees(Contexte c) {
        Instant limite = c.maintenant().minus(NON_TRAITEE);
        return c.alertesActives().stream().filter(a -> "OUVERTE".equals(a.statut()) && a.ouverteAt().isBefore(limite))
                .sorted(Comparator.comparing(AlerteEspace::ouverteAt)).toList();
    }

    /** Délai moyen (minutes) entre l'ouverture et l'instant donné, sur les alertes qui l'ont atteint. */
    static Double delaiMoyen(List<AlerteEspace> alertes, Function<AlerteEspace, Instant> fin) {
        List<Double> d = alertes.stream().filter(a -> fin.apply(a) != null)
                .map(a -> Duration.between(a.ouverteAt(), fin.apply(a)).toMillis() / 60_000.0).toList();
        return d.isEmpty() ? null : d.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private static List<AlerteEspace> alertesDe(Contexte c, String code) {
        return c.alertesActives().stream().filter(a -> code.equals(a.code())).toList();
    }

    private static String libelleAlertes(List<AlerteEspace> alertes) {
        return Commun.majuscule(Redaction.liste(alertes.stream().map(a -> Redaction.probleme(a.metrique()))
                .filter(Objects::nonNull).distinct().toList()));
    }

    private static String libelleIntervention(InterventionInfo i) {
        String technicien = i.technicienNom() != null ? i.technicienNom() : i.technicien();
        return ("EN_COURS".equals(i.statut()) ? "En cours" : "Planifiée") + (technicien != null ? " (" + technicien + ")" : "");
    }

    static String libelleCommande(String type) {
        return switch (type) {
            case "REDEMARRER_COEUR" -> "Redémarrage";
            case "MODE_ECONOMIE" -> "Mode économie";
            case "CHANGER_CONTENU_ECRAN" -> "Changement de contenu";
            default -> type;
        };
    }

}
