package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.CalculAudience;
import tn.tukhnanutha.rapports.domaine.CalculDisponibilite;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Espace;
import tn.tukhnanutha.rapports.domaine.Point;
import tn.tukhnanutha.rapports.domaine.espaces.Contexte.EtatPorteur;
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
import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.pluriel;

/** TPUB « Mes écrans » : écrans allumés, disponibilité, contenu affiché, mode économie, audience estimée. */
final class EspaceEcrans {

    private EspaceEcrans() {
    }

    static EspaceDto construire(Contexte c) {
        List<EtatPorteur> suivis = c.suivis().stream().filter(EtatPorteur::avecEcran).toList();
        List<EtatPorteur> actifs = suivis.stream().filter(EtatPorteur::enService).toList();
        List<EtatPorteur> injoignables = actifs.stream().filter(c::injoignable).toList();
        List<EtatPorteur> eteints = actifs.stream()
                .filter(p -> !c.injoignable(p) && Boolean.FALSE.equals(p.ecranActif()))
                .sorted(Comparator.comparing(EtatPorteur::ecranEteintDepuis, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        long allumes = actifs.size() - injoignables.size() - eteints.size();
        long economie = actifs.stream().filter(p -> Boolean.TRUE.equals(p.modeEconomie())).count();

        Set<String> codes = Commun.codes(actifs);
        List<Horaire> horaires = c.horairesDe(codes, c.horaires());
        List<Horaire> precedents = c.horairesDe(codes, c.horairesPrecedents());
        Double dispo = CalculDisponibilite.tauxEcrans(horaires);
        Double dispoAvant = CalculDisponibilite.tauxEcrans(precedents);
        Map<String, String> villes = actifs.stream().collect(Collectors.toMap(EtatPorteur::code, p -> c.ville(p.code())));
        CalculAudience.Resultat audience = CalculAudience.calculer(horaires,
                c.audiences().stream().filter(a -> codes.contains(a.code())).toList(), villes);
        Double audienceAvant = Redaction.personnes(CalculAudience.calculer(precedents, List.of(), villes).moyenneSimultanee());

        List<Chiffre> chiffres = List.of(
                Redaction.compte("ecrans-allumes", "Écrans allumés", allumes, actifs.size(), Sens.HAUSSE,
                        c.reglages().objectifEcransPct(), "Écrans qui affichent en ce moment"),
                Redaction.chiffre("disponibilite", "Temps d'écran allumé", dispo, "%", dispoAvant, Sens.HAUSSE,
                        c.reglages().objectifEcransPct(), "Part du temps où vos écrans étaient allumés sur la période"),
                Redaction.chiffre("audience", "Personnes autour de vos écrans", Redaction.personnes(audience.moyenneSimultanee()), "",
                        audienceAvant, Sens.HAUSSE, null, "Personnes connectées au Wi-Fi des Porteurs, en moyenne à tout moment"),
                Redaction.compte("economie", "Écrans en mode économie", economie, actifs.size(), Sens.NEUTRE, null,
                        "Luminosité réduite pour économiser l'énergie"));

        List<String> synthese = new ArrayList<>();
        if (actifs.isEmpty()) {
            synthese.add("Aucun écran n'est en service pour le moment.");
        } else if (eteints.isEmpty() && injoignables.isEmpty()) {
            synthese.add(actifs.size() == 1 ? "Votre écran fonctionne." : "Vos " + actifs.size() + " écrans fonctionnent tous.");
        } else {
            synthese.add(allumes + " écrans sur " + actifs.size() + " fonctionnent.");
        }
        if (!eteints.isEmpty()) {
            EtatPorteur p = eteints.get(0);
            synthese.add(p.code() + " (" + c.ville(p.code()) + ") est éteint depuis "
                    + Redaction.depuis(p.ecranEteintDepuis(), c.maintenant()) + ", " + Commun.phraseIntervention(c, p.code())
                    + (eteints.size() > 1 ? " ; " + pluriel(eteints.size() - 1, "autre écran est éteint", "autres écrans sont éteints") : "") + ".");
        }
        if (!injoignables.isEmpty()) {
            synthese.add(Redaction.liste(injoignables.stream().map(EtatPorteur::code).limit(3).toList())
                    + (injoignables.size() > 1 ? " ne donnent" : " ne donne") + " plus de nouvelles : l'état de l'écran est inconnu.");
        }
        if (dispo != null) {
            String ville = audience.parVille().stream().filter(p -> p.valeur() != null)
                    .max(Comparator.comparing(Point::valeur)).map(Point::libelle).orElse(null);
            synthese.add("Sur la période, vos écrans ont été allumés " + nombre(dispo) + " % du temps (objectif "
                    + nombre(c.reglages().objectifEcransPct()) + " %)"
                    + (audience.moyenneSimultanee() != null ? " ; en moyenne " + nombre(Redaction.personnes(audience.moyenneSimultanee()))
                    + " personnes sont connectées autour d'eux" + (ville != null ? ", surtout à " + ville : "") : "") + ".");
        }

        List<EtatPorteur> sansIntervention = eteints.stream().filter(p -> c.interventionOuverte(p.code()).isEmpty()).toList();
        String recommandation;
        if (!sansIntervention.isEmpty()) {
            recommandation = "Planifier une intervention sur " + Redaction.liste(sansIntervention.stream()
                    .map(EtatPorteur::code).limit(3).toList()) + " : écran éteint sans intervention prévue.";
        } else if (dispo != null && dispo < c.reglages().objectifEcransPct()) {
            recommandation = "Surveiller les écrans de " + pireVille(horaires, c)
                    + " : c'est là qu'ils sont le plus souvent éteints.";
        } else {
            recommandation = "Aucune action nécessaire : vos écrans tiennent l'objectif.";
        }

        var carte = Commun.carte(suivis.stream().map(p -> {
            if (p.enMaintenance()) {
                return Commun.point(p, Etat.INACTIF, "En maintenance");
            }
            if (c.injoignable(p)) {
                return Commun.point(p, Etat.ATTENTION, "Sans nouvelles depuis " + Redaction.depuis(c.injoignableDepuis(p), c.maintenant()));
            }
            if (Boolean.FALSE.equals(p.ecranActif())) {
                return Commun.point(p, Etat.PROBLEME, "Éteint depuis " + Redaction.depuis(p.ecranEteintDepuis(), c.maintenant()));
            }
            return Commun.point(p, Etat.OK, "Allumé · " + Redaction.contenu(p.contenuEcran()));
        }).toList());

        Map<String, List<Horaire>> parPorteur = horaires.stream().collect(Collectors.groupingBy(Horaire::code));
        List<Ligne> lignes = suivis.stream().map(p -> {
            List<Horaire> siens = parPorteur.getOrDefault(p.code(), List.of());
            Etat etat = p.enMaintenance() ? Etat.INACTIF : c.injoignable(p) ? Etat.ATTENTION
                    : Boolean.FALSE.equals(p.ecranActif()) ? Etat.PROBLEME : Etat.OK;
            String ecran = p.enMaintenance() ? "En maintenance" : c.injoignable(p) ? "Sans nouvelles"
                    : Boolean.FALSE.equals(p.ecranActif()) ? "Éteint depuis " + Redaction.depuis(p.ecranEteintDepuis(), c.maintenant())
                    : "Allumé";
            return new Ligne(p.code(), c.ville(p.code()), etat, Commun.valeurs(
                    "ecran", ecran,
                    "contenu", Redaction.contenu(p.contenuEcran()),
                    "economie", Boolean.TRUE.equals(p.modeEconomie()) ? "Oui" : "Non",
                    "personnes", p.utilisateurs() == null ? "—" : String.valueOf(p.utilisateurs()),
                    "allume", Redaction.nombre(CalculDisponibilite.tauxEcrans(siens), "%")));
        }).toList();
        Tableau tableau = new Tableau(List.of(new Colonne("ecran", "Écran"), new Colonne("contenu", "Contenu affiché"),
                new Colonne("economie", "Mode économie"), new Colonne("personnes", "Personnes connectées"),
                new Colonne("allume", "Allumé sur la période")), lignes);

        Map<String, List<Double>> heures = new LinkedHashMap<>();
        heures.put("Personnes", audience.parHeure().stream().map(Point::valeur).toList());
        Map<String, List<Double>> villesAudience = new LinkedHashMap<>();
        villesAudience.put("Personnes", audience.parVille().stream().map(Point::valeur).toList());
        List<Graphique> graphiques = List.of(
                Commun.courbes("Temps d'écran allumé", "%", c.periode().tranches(), Map.of("Écrans allumés",
                        t -> CalculDisponibilite.tauxEcrans(horaires.stream()
                                .filter(h -> !h.heure().isBefore(t.debut()) && h.heure().isBefore(t.fin())).toList()))),
                Commun.barres("Audience par heure de la journée", "personnes",
                        audience.parHeure().stream().map(Point::libelle).toList(), heures),
                Commun.barres("Audience par ville", "personnes",
                        audience.parVille().stream().map(Point::libelle).toList(), villesAudience));

        List<List<String>> eteintParPorteur = horaires.stream()
                .collect(Collectors.groupingBy(Horaire::code, Collectors.summingDouble(Horaire::nbMesures)))
                .keySet().stream().sorted()
                .map(code -> List.of(code, c.ville(code), Redaction.nombre(c.releves().stream()
                        .filter(r -> r.code().equals(code)).mapToDouble(Contexte.Releve::ecranEteintSecondes).sum() / 60.0, "min")))
                .toList();
        List<Detail> details = List.of(
                new Detail("Temps d'écran éteint par Porteur", List.of("Porteur", "Ville", "Écran éteint"), eteintParPorteur),
                new Detail("Détail technique", List.of("Indicateur", "Valeur"), List.of(
                        List.of("Mesures avec écran", String.valueOf(horaires.stream().mapToLong(Horaire::mesuresAvecEcran).sum())),
                        List.of("Mesures écran allumé", String.valueOf(horaires.stream().mapToLong(Horaire::mesuresEcranActif).sum())),
                        List.of("Écrans injoignables", String.valueOf(injoignables.size())))));

        return new EspaceDto(c.filiale().name(), Espace.ECRANS, Espace.ECRANS.titre(), c.periode().libelle(),
                c.periode().debut(), c.periode().fin(), c.maintenant(), synthese, recommandation, chiffres, carte, tableau,
                graphiques, Commun.incidentsAlertes(c, "ECRAN_ACTIF"::equals), details);
    }

    /** Ville où les écrans ont passé le plus de temps éteints. */
    private static String pireVille(List<Horaire> horaires, Contexte c) {
        Map<String, double[]> parVille = new LinkedHashMap<>();
        horaires.forEach(h -> {
            double[] v = parVille.computeIfAbsent(c.ville(h.code()), k -> new double[2]);
            v[0] += h.mesuresAvecEcran() - h.mesuresEcranActif();
            v[1] += h.mesuresAvecEcran();
        });
        return parVille.entrySet().stream().filter(e -> e.getValue()[1] > 0)
                .max(Comparator.comparingDouble(e -> e.getValue()[0] / e.getValue()[1]))
                .map(Map.Entry::getKey).orElse("votre parc");
    }
}
