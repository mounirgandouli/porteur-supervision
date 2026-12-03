package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.CalculAudience;
import tn.tukhnanutha.rapports.domaine.CalculDisponibilite.Durees;
import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Donnees.Transition;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.nombre;

/** AEROLINK « Mon réseau » : Porteurs connectés, débit moyen, coupures, utilisateurs Wi-Fi. */
final class EspaceReseau {

    private EspaceReseau() {
    }

    /** Coupure : un Porteur injoignable de debut à fin (fin null = encore en cours). */
    record Coupure(String code, Instant debut, Instant fin) {
    }

    static EspaceDto construire(Contexte c) {
        List<EtatPorteur> suivis = c.suivis();
        List<EtatPorteur> actifs = c.enService();
        List<EtatPorteur> injoignables = actifs.stream().filter(c::injoignable)
                .sorted(Comparator.comparing(c::injoignableDepuis, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
        long connectes = actifs.size() - injoignables.size();
        Set<String> codes = Commun.codes(actifs);

        List<Releve> releves = c.relevesDe(codes, c.releves());
        List<Releve> precedents = c.relevesDe(codes, c.relevesPrecedents());
        Double debit = debitMoyen(releves);
        Double debitAvant = debitMoyen(precedents);
        Durees dispo = Durees.AUCUNE;
        Durees dispoAvant = Durees.AUCUNE;
        for (EtatPorteur p : actifs) {
            dispo = dispo.plus(c.disponibilite(p.code(), c.periode().debut(), c.periode().fin()));
            dispoAvant = dispoAvant.plus(c.disponibilite(p.code(), c.debutPrecedent(), c.finPrecedente()));
        }
        Map<String, String> villes = actifs.stream().collect(Collectors.toMap(EtatPorteur::code, p -> c.ville(p.code())));
        List<Horaire> horaires = c.horairesDe(codes, c.horaires());
        CalculAudience.Resultat audience = CalculAudience.calculer(horaires, List.of(), villes);
        Double audienceAvant = Redaction.personnes(CalculAudience.calculer(c.horairesDe(codes, c.horairesPrecedents()),
                List.of(), villes).moyenneSimultanee());

        List<Chiffre> chiffres = List.of(
                Redaction.compte("connectes", "Porteurs connectés", connectes, actifs.size(), Sens.HAUSSE,
                        c.reglages().objectifConnectesPct(), "Porteurs qui communiquent en ce moment"),
                Redaction.chiffre("disponibilite", "Temps connecté", dispo.tauxReseau(), "%", dispoAvant.tauxReseau(),
                        Sens.HAUSSE, c.reglages().objectifConnectesPct(), "Part du temps où vos Porteurs étaient joignables"),
                Redaction.chiffre("debit", "Débit moyen", debit, "Mbit/s", debitAvant, Sens.HAUSSE,
                        c.reglages().objectifDebitMbps(), "Vitesse moyenne de la connexion Internet"),
                Redaction.chiffre("utilisateurs", "Utilisateurs Wi-Fi", Redaction.personnes(audience.moyenneSimultanee()), "", audienceAvant,
                        Sens.HAUSSE, null, "Personnes connectées en même temps, en moyenne"));

        List<Coupure> coupures = coupures(c, codes);
        List<String> synthese = new ArrayList<>();
        synthese.add(actifs.isEmpty() ? "Aucun Porteur n'est en service."
                : injoignables.isEmpty() ? "Vos " + actifs.size() + " Porteurs sont connectés."
                : connectes + " Porteurs sur " + actifs.size() + " sont connectés.");
        if (!injoignables.isEmpty()) {
            EtatPorteur p = injoignables.get(0);
            synthese.add(p.code() + " (" + c.ville(p.code()) + ") est hors ligne depuis "
                    + Redaction.depuis(c.injoignableDepuis(p), c.maintenant()) + ", " + Commun.phraseIntervention(c, p.code())
                    + (injoignables.size() > 1 ? " ; " + Redaction.pluriel(injoignables.size() - 1, "autre Porteur est", "autres Porteurs sont") + " hors ligne" : "") + ".");
        }
        if (debit != null) {
            String evolution = Redaction.evolution(Point.arrondir(debit), Point.arrondir(debitAvant));
            synthese.add("Le débit moyen est de " + nombre(debit) + " Mbit/s" + (evolution.isEmpty() ? "" : ", " + evolution)
                    + " ; " + Redaction.pluriel(coupures.size(), "coupure", "coupures") + " sur la période.");
        }
        pic(releves, c).ifPresent(synthese::add);

        List<EtatPorteur> sansIntervention = injoignables.stream().filter(p -> c.interventionOuverte(p.code()).isEmpty()).toList();
        String recommandation;
        if (!sansIntervention.isEmpty()) {
            recommandation = "Planifier une intervention sur " + Redaction.liste(sansIntervention.stream()
                    .map(EtatPorteur::code).limit(3).toList()) + " : hors ligne sans intervention prévue.";
        } else if (debit != null && debit < c.reglages().objectifDebitMbps()) {
            recommandation = "Vérifier les liaisons de " + villeDebitMin(releves, c) + " : c'est là que le débit est le plus faible.";
        } else {
            recommandation = "Aucune action nécessaire : votre réseau tient l'objectif.";
        }

        var carte = Commun.carte(suivis.stream().map(p -> {
            if (p.enMaintenance()) {
                return Commun.point(p, Etat.INACTIF, "En maintenance");
            }
            if (c.injoignable(p)) {
                return Commun.point(p, Etat.PROBLEME, "Hors ligne depuis " + Redaction.depuis(c.injoignableDepuis(p), c.maintenant()));
            }
            boolean lent = p.debitMbps() != null && p.debitMbps() < c.reglages().debitFaibleMbps();
            return Commun.point(p, lent ? Etat.ATTENTION : Etat.OK, (lent ? "Débit faible · " : "Connecté · ")
                    + nombre(p.debitMbps(), "Mbit/s"));
        }).toList());

        List<Ligne> lignes = suivis.stream().map(p -> {
            Durees d = c.disponibilite(p.code(), c.periode().debut(), c.periode().fin());
            boolean horsLigne = c.injoignable(p);
            Etat etat = p.enMaintenance() ? Etat.INACTIF : horsLigne ? Etat.PROBLEME
                    : p.debitMbps() != null && p.debitMbps() < c.reglages().debitFaibleMbps() ? Etat.ATTENTION : Etat.OK;
            return new Ligne(p.code(), c.ville(p.code()), etat, Commun.valeurs(
                    "connexion", p.enMaintenance() ? "En maintenance" : horsLigne
                            ? "Hors ligne depuis " + Redaction.depuis(c.injoignableDepuis(p), c.maintenant()) : "Connecté",
                    "debit", horsLigne ? "—" : nombre(p.debitMbps(), "Mbit/s"),
                    "utilisateurs", horsLigne || p.utilisateurs() == null ? "—" : String.valueOf(p.utilisateurs()),
                    "connecte", nombre(d.tauxReseau(), "%")));
        }).toList();
        Tableau tableau = new Tableau(List.of(new Colonne("connexion", "Connexion"), new Colonne("debit", "Débit actuel"),
                new Colonne("utilisateurs", "Utilisateurs"), new Colonne("connecte", "Connecté sur la période")), lignes);

        Map<String, List<Releve>> parVille = Commun.parVille(releves, Releve::code, c);
        Map<String, List<Double>> debits = new LinkedHashMap<>();
        debits.put("Débit moyen", parVille.values().stream().map(EspaceReseau::debitMoyen).toList());
        Function<tn.tukhnanutha.rapports.domaine.Periode.Tranche, Double> connecteTranche = t -> {
            Durees d = Durees.AUCUNE;
            for (EtatPorteur p : actifs) {
                d = d.plus(c.disponibilite(p.code(), t.debut(), t.fin()));
            }
            return d.tauxReseau();
        };
        List<Graphique> graphiques = List.of(
                Commun.courbes("Temps connecté", "%", c.periode().tranches(), Map.of("Connecté", connecteTranche)),
                Commun.barres("Débit moyen par ville", "Mbit/s", new ArrayList<>(parVille.keySet()), debits),
                Commun.courbes("Utilisateurs Wi-Fi", "personnes", c.periode().tranches(), Map.of("Utilisateurs", t ->
                        CalculAudience.calculer(horaires.stream().filter(h -> !h.heure().isBefore(t.debut())
                                && h.heure().isBefore(t.fin())).toList(), List.of(), villes).moyenneSimultanee())));

        List<Incident> incidents = new ArrayList<>(coupures.stream()
                .sorted(Comparator.comparing(Coupure::debut).reversed()).limit(Commun.INCIDENTS_MAX)
                .map(k -> new Incident(k.debut(), k.fin(), k.code(), c.ville(k.code()), "Coupure de connexion",
                        "importante", Redaction.duree(Duration.between(k.debut(), k.fin() == null ? c.maintenant() : k.fin())),
                        k.fin() == null ? "en cours" : "terminée"))
                .toList());
        incidents.addAll(Commun.incidentsAlertes(c, "DEBIT_MBPS"::equals));

        List<List<String>> pics = parVille.entrySet().stream()
                .map(e -> List.of(e.getKey(), String.valueOf(e.getValue().stream().mapToInt(Releve::maxUtilisateurs).max().orElse(0))))
                .toList();
        List<Detail> details = List.of(
                new Detail("Coupures de la période", List.of("Porteur", "Ville", "Début", "Durée"), coupures.stream()
                        .map(k -> List.of(k.code(), c.ville(k.code()), Redaction.date(k.debut(), c.zone()),
                                Redaction.duree(Duration.between(k.debut(), k.fin() == null ? c.maintenant() : k.fin()))))
                        .toList()),
                new Detail("Pics d'utilisateurs par ville", List.of("Ville", "Pic (personnes sur un Porteur)"), pics));

        return new EspaceDto(c.filiale().name(), Espace.RESEAU, Espace.RESEAU.titre(), c.periode().libelle(),
                c.periode().debut(), c.periode().fin(), c.maintenant(), synthese, recommandation, chiffres, carte, tableau,
                graphiques, incidents, details);
    }

    static Double debitMoyen(List<Releve> releves) {
        return Redaction.moyenne(releves.stream().mapToDouble(Releve::sommeDebit).sum(),
                releves.stream().mapToLong(Releve::nbMesures).sum());
    }

    /** Périodes HORS_LIGNE (topic « statuts ») qui recoupent la période. */
    static List<Coupure> coupures(Contexte c, Set<String> codes) {
        List<Coupure> coupures = new ArrayList<>();
        for (String code : codes) {
            Instant debut = null;
            for (Transition t : c.statuts().getOrDefault(code, List.of())) {
                if ("HORS_LIGNE".equals(t.nouveau()) && debut == null) {
                    debut = t.instant();
                } else if (!"HORS_LIGNE".equals(t.nouveau()) && debut != null) {
                    ajouter(coupures, c, code, debut, t.instant());
                    debut = null;
                }
            }
            if (debut != null) {
                ajouter(coupures, c, code, debut, null);
            }
        }
        return coupures;
    }

    private static void ajouter(List<Coupure> coupures, Contexte c, String code, Instant debut, Instant fin) {
        if ((fin == null || fin.isAfter(c.periode().debut())) && debut.isBefore(c.periode().fin())) {
            coupures.add(new Coupure(code, debut, fin));
        }
    }

    private static java.util.Optional<String> pic(List<Releve> releves, Contexte c) {
        return releves.stream().max(Comparator.comparingInt(Releve::maxUtilisateurs))
                .filter(r -> r.maxUtilisateurs() > 0)
                .map(r -> "Le pic d'utilisateurs a été atteint à " + c.ville(r.code()) + " (" + r.maxUtilisateurs()
                        + " personnes sur " + r.code() + ", le " + Redaction.date(r.heure(), c.zone()) + ").");
    }

    private static String villeDebitMin(List<Releve> releves, Contexte c) {
        return Commun.parVille(releves, Releve::code, c).entrySet().stream()
                .filter(e -> debitMoyen(e.getValue()) != null)
                .min(Comparator.comparing(e -> debitMoyen(e.getValue()))).map(Map.Entry::getKey).orElse("votre parc");
    }
}
