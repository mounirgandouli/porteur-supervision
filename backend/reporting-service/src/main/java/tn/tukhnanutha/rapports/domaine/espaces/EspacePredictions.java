package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.CalculPredictions;
import tn.tukhnanutha.rapports.domaine.Donnees.AnomalieInfo;
import tn.tukhnanutha.rapports.domaine.Donnees.PredictionInfo;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Detail;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Sens;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.nombre;
import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.pluriel;

/**
 * Prédictions de l'IA (BF8) ajoutées à l'espace d'une filiale, selon son métier : batteries à risque (énergie),
 * anomalies d'écran (TPUB), de débit (AEROLINK), de température (ANEO), alertes préventives et pannes anticipées
 * (TPOT). Une phrase s'ajoute à la synthèse, un ou deux chiffres clés et un tableau détaillé.
 */
public final class EspacePredictions {

    /** Autonomie prévue (heures simulées) en dessous de laquelle une batterie est citée comme à risque. */
    static final double AUTONOMIE_A_RISQUE_H = 6;
    static final int RISQUE_A_SIGNALER = 50;
    private static final Map<String, String> NOMS_ANOMALIES = Map.of(
            "ECRAN", "d'écran", "DEBIT", "de débit", "TEMPERATURE", "de température");

    /**
     * @param predictions  dernière prédiction de chaque Porteur suivi
     * @param anomalies    anomalies détectées pendant la période
     * @param anticipation pannes anticipées sur la période (toutes filiales)
     */
    public record ContextePredictions(List<PredictionInfo> predictions, List<AnomalieInfo> anomalies,
                                      CalculPredictions.Resultat anticipation) {
    }

    private EspacePredictions() {
    }

    public static EspaceDto completer(EspaceDto e, Contexte c, ContextePredictions p) {
        Set<String> suivis = Commun.codes(c.suivis());
        List<PredictionInfo> predictions = p.predictions().stream()
                .filter(x -> suivis.contains(x.code()) && x.estActuelle(c.maintenant())).toList();
        return switch (c.filiale().espace()) {
            case ENERGIE -> energie(e, c, predictions);
            case ECRANS -> anomalies(e, c, p.anomalies(), "ECRAN");
            case RESEAU -> anomalies(e, c, p.anomalies(), "DEBIT");
            case METEO -> anomalies(e, c, p.anomalies(), "TEMPERATURE");
            case OPERATIONS -> operations(e, c, p);
            case DONNEES -> e;
        };
    }

    private static EspaceDto energie(EspaceDto e, Contexte c, List<PredictionInfo> predictions) {
        List<PredictionInfo> aRisque = predictions.stream()
                .filter(x -> (x.autonomieH() != null && x.autonomieH() < AUTONOMIE_A_RISQUE_H)
                        || (x.risque() >= RISQUE_A_SIGNALER && "BATTERIE_PCT".equals(x.metriqueAlerte())))
                .sorted(Comparator.comparing((PredictionInfo x) -> x.autonomieH() == null ? Double.MAX_VALUE : x.autonomieH())
                        .thenComparing(Comparator.comparingInt(PredictionInfo::risque).reversed()))
                .toList();
        String phrase;
        if (predictions.isEmpty()) {
            phrase = "Évaluation actuelle indisponible : aucune prédiction récente. Les données historiques restent consultables.";
        } else if (aRisque.isEmpty()) {
            phrase = "Aucune batterie à risque parmi les seules prédictions encore valides (couverture partielle possible).";
        } else {
            PredictionInfo premier = aRisque.get(0);
            phrase = "L'IA prévoit " + pluriel(aRisque.size(), "Porteur", "Porteurs") + " à risque de panne de batterie : "
                    + premier.code() + " (" + c.ville(premier.code()) + ") "
                    + (premier.autonomieH() != null && premier.autonomieH() > 0
                    ? "pourrait passer sous 20 % dans " + nombre(premier.autonomieH(), "h simulées") : "est déjà sous 20 %")
                    + " (risque " + premier.risque() + "/100).";
        }
        Double plusCourte = predictions.stream().map(PredictionInfo::autonomieH).filter(a -> a != null)
                .min(Double::compare).orElse(null);
        List<Chiffre> chiffres = List.of(
                Redaction.compte("ia-batteries", "Batteries à risque (IA)", aRisque.size(), predictions.size(), Sens.BAISSE,
                        null, "Autonomie prévue sous " + nombre(AUTONOMIE_A_RISQUE_H) + " h ou risque de panne de batterie"),
                Redaction.chiffre("ia-autonomie", "Autonomie prévue la plus courte (IA)", plusCourte, "h", null,
                        Sens.HAUSSE, null, "Heures simulées avant de passer sous 20 % ; estimation plafonnée à 24 h, risque non calibré"));
        Detail detail = new Detail("Prédictions de l'IA : batteries à risque",
                List.of("Porteur", "Ville", "Batterie", "Autonomie prévue", "Risque", "Explication"),
                aRisque.stream().map(x -> List.of(x.code(), c.ville(x.code()), nombre(x.batteriePct(), "%"),
                        nombre(x.autonomieH(), "h"), x.risque() + "/100", texte(x.explication()))).toList());
        return ajouter(e, phrase, chiffres, detail);
    }

    private static EspaceDto anomalies(EspaceDto e, Contexte c, List<AnomalieInfo> toutes, String metrique) {
        List<AnomalieInfo> siennes = toutes.stream().filter(a -> metrique.equals(a.metrique()))
                .sorted(Comparator.comparing(AnomalieInfo::debut).reversed()).toList();
        String nom = NOMS_ANOMALIES.get(metrique);
        String phrase;
        if (siennes.isEmpty()) {
            phrase = "L'IA n'a détecté aucune anomalie " + nom + " sur la période.";
        } else {
            AnomalieInfo derniere = siennes.get(0);
            long porteurs = siennes.stream().map(AnomalieInfo::code).distinct().count();
            phrase = "L'IA a détecté " + pluriel(siennes.size(), "anomalie", "anomalies") + " " + nom + " sur "
                    + pluriel(porteurs, "Porteur", "Porteurs") + " ; la plus récente : " + derniere.code() + " ("
                    + c.ville(derniere.code()) + "), " + minuscule(texte(derniere.explication())) + ".";
        }
        List<Chiffre> chiffres = List.of(Redaction.chiffre("ia-anomalies", "Anomalies " + nom + " (IA)",
                (double) siennes.size(), "", null, Sens.BAISSE, null,
                "Comportements inhabituels détectés par l'IA (Isolation Forest) sur la période"));
        Detail detail = new Detail("Anomalies " + nom + " détectées par l'IA",
                List.of("Porteur", "Ville", "Début", "Durée", "Explication"),
                siennes.stream().limit(50).map(a -> List.of(a.code(), c.ville(a.code()), Redaction.date(a.debut(), c.zone()),
                        a.fin() == null ? "—" : CalculPredictions.duree(Duration.between(a.debut(), a.fin()).toSeconds()),
                        texte(a.explication()))).toList());
        return ajouter(e, phrase, chiffres, detail);
    }

    private static EspaceDto operations(EspaceDto e, Contexte c, ContextePredictions p) {
        CalculPredictions.Resultat r = p.anticipation();
        String phrase = "L'IA a émis " + pluriel(r.alertesPreventives(), "alerte préventive", "alertes préventives")
                + " sur la période" + (r.pannes() == 0 ? " ; aucune panne à anticiper."
                : " et anticipé " + r.anticipees() + " panne" + (r.anticipees() > 1 ? "s" : "") + " sur " + r.pannes()
                + " (" + nombre(r.tauxAnticipation(), "%") + ")"
                + (r.gainMoyenTexte() != null ? ", en moyenne " + r.gainMoyenTexte() + " avant l'alerte" : "") + ".");
        List<Chiffre> chiffres = List.of(
                Redaction.chiffre("ia-preventives", "Alertes préventives (IA)", (double) r.alertesPreventives(), "", null,
                        Sens.NEUTRE, null, "Alertes ouvertes par l'IA avant une panne probable"),
                Redaction.chiffre("ia-anticipees", "Pannes anticipées par l'IA", r.tauxAnticipation(), "%", null,
                        Sens.HAUSSE, null, "Part des pannes précédées d'une alerte préventive"));
        List<List<String>> lignes = new ArrayList<>();
        r.detail().forEach(d -> lignes.add(List.of(d.code(), c.ville(d.code()), Redaction.probleme(d.metrique()),
                Redaction.date(d.preventiveAt(), c.zone()), Redaction.date(d.panneAt(), c.zone()),
                CalculPredictions.duree(d.gainSecondes()))));
        Detail anticipees = new Detail("Pannes anticipées par l'IA",
                List.of("Porteur", "Ville", "Panne", "Alerte préventive", "Panne constatée", "Temps gagné"), lignes);
        Detail risques = new Detail("Porteurs les plus à risque (IA)", List.of("Porteur", "Ville", "Risque", "Autonomie prévue", "Explication"),
                r.porteursARisque().stream().map(x -> List.of(x.code(), c.ville(x.code()), x.risque() + "/100",
                        nombre(x.autonomieH(), "h"), texte(x.explication()))).toList());
        EspaceDto avecAnticipation = ajouter(e, phrase, chiffres, anticipees);
        return ajouter(avecAnticipation, null, List.of(), risques);
    }

    private static EspaceDto ajouter(EspaceDto e, String phrase, List<Chiffre> chiffres, Detail detail) {
        List<String> synthese = new ArrayList<>(e.synthese());
        if (phrase != null) {
            synthese.add(phrase);
        }
        List<Chiffre> tousChiffres = new ArrayList<>(e.chiffres());
        tousChiffres.addAll(chiffres);
        List<Detail> details = new ArrayList<>(e.details());
        details.add(detail);
        return new EspaceDto(e.filiale(), e.espace(), e.titre(), e.periode(), e.debut(), e.fin(), e.genereLe(), synthese,
                e.recommandation(), tousChiffres, e.carte(), e.porteurs(), e.graphiques(), e.incidents(), details);
    }

    private static String texte(String s) {
        return s == null ? "—" : s;
    }

    private static String minuscule(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }
}
