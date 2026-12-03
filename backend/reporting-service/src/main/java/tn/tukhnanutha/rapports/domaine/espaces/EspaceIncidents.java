package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.CalculIncidents;
import tn.tukhnanutha.rapports.domaine.Donnees.IncidentInfo;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Chiffre;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Detail;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;
import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.Sens;

import java.util.ArrayList;
import java.util.List;

import static tn.tukhnanutha.rapports.domaine.espaces.Redaction.nombre;

/**
 * Incidents et SLA (BF11) ajoutés à l'espace d'une filiale : une phrase de synthèse, deux chiffres clés (SLA
 * d'acquittement et de résolution respectés) et un tableau par priorité. L'espace TPOT (exploitation) ajoute le détail
 * par technicien.
 */
public final class EspaceIncidents {

    private EspaceIncidents() {
    }

    /** @param incidents incidents de la période, déjà restreints aux alertes de la filiale */
    public static EspaceDto completer(EspaceDto e, Contexte c, List<IncidentInfo> incidents) {
        boolean exploitation = c.filiale().voitTout();
        CalculIncidents.Resultat r = CalculIncidents.calculer(incidents, c.maintenant(), exploitation);
        CalculIncidents.Ligne g = r.global();

        List<Chiffre> chiffres = List.of(
                Redaction.chiffre("sla-acquittement", "SLA d'acquittement respecté", g.tauxAcquittement(), "%", null,
                        Sens.HAUSSE, null, "Incidents acquittés dans le délai de leur priorité, parmi ceux dont l'échéance est connue"),
                Redaction.chiffre("sla-resolution", "SLA de résolution respecté", g.tauxResolution(), "%", null,
                        Sens.HAUSSE, null, "Incidents résolus dans le délai de leur priorité, parmi ceux dont l'échéance est connue"));

        List<List<String>> lignes = new ArrayList<>();
        r.parPriorite().forEach(l -> lignes.add(ligne(l, Libelle.priorite(l.cle()))));
        Detail parPriorite = new Detail("Incidents et SLA par priorité",
                List.of("Priorité", "Incidents", "Acquittement dans le délai", "Résolution dans le délai",
                        "Délai moyen d'acquittement", "Délai moyen de résolution", "Escaladés"), lignes);

        EspaceDto resultat = ajouter(e, r.synthese(), chiffres, parPriorite);
        if (exploitation && r.parTechnicien() != null && !r.parTechnicien().isEmpty()) {
            List<List<String>> techniciens = new ArrayList<>();
            r.parTechnicien().forEach(l -> techniciens.add(ligne(l, l.cle())));
            resultat = ajouter(resultat, null, List.of(), new Detail("Incidents et SLA par technicien",
                    List.of("Technicien", "Incidents", "Acquittement dans le délai", "Résolution dans le délai",
                            "Délai moyen d'acquittement", "Délai moyen de résolution", "Escaladés"), techniciens));
        }
        return resultat;
    }

    private static List<String> ligne(CalculIncidents.Ligne l, String cle) {
        return List.of(cle, String.valueOf(l.total()), nombre(l.tauxAcquittement(), "%"), nombre(l.tauxResolution(), "%"),
                nombre(l.delaiMoyenAcquittementMin(), "min"), nombre(l.delaiMoyenResolutionMin(), "min"),
                String.valueOf(l.escalades1()));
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

    /** Libellés français des priorités. */
    static final class Libelle {
        private Libelle() {
        }

        static String priorite(String p) {
            return switch (p) {
                case "CRITIQUE" -> "Critique";
                case "HAUTE" -> "Haute";
                case "MOYENNE" -> "Moyenne";
                case "BASSE" -> "Basse";
                default -> p;
            };
        }
    }
}
