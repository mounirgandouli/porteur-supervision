package tn.tukhnanutha.rapports.export;

import tn.tukhnanutha.rapports.domaine.Section;
import tn.tukhnanutha.rapports.dto.IndicateursDto;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/** Libellés et mises en forme communs aux exports PDF et Excel. */
final class Libelles {

    private Libelles() {
    }

    static final String TITRE = "Rapport de supervision des Porteurs";

    static final Map<Section, String> SECTIONS = Map.of(
            Section.DISPONIBILITE, "Disponibilité",
            Section.DISPONIBILITE_RESEAU, "Disponibilité réseau",
            Section.DISPONIBILITE_ECRANS, "Disponibilité des écrans",
            Section.ENERGIE, "Énergie",
            Section.ALERTES, "Alertes",
            Section.COMMANDES, "Commandes à distance",
            Section.INTERVENTIONS, "Interventions",
            Section.AUDIENCE, "Audience Wi-Fi",
            Section.INCIDENTS, "Incidents et SLA");

    static final Map<String, String> COMMANDES = Map.of(
            "REDEMARRER_COEUR", "Redémarrer un cœur",
            "MODE_ECONOMIE", "Mode économie",
            "CHANGER_CONTENU_ECRAN", "Changer le contenu écran");

    static String filtres(IndicateursDto d) {
        return "Ville : " + (d.ville() == null ? "toutes" : d.ville())
                + " ; type : " + (d.type() == null ? "tous" : d.type())
                + " ; " + d.nombrePorteurs() + " Porteur(s)";
    }

    static String genereLe(IndicateursDto d, ZoneId zone) {
        return DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.FRANCE).format(d.genereLe().atZone(zone));
    }

    static String nombre(Double x, String unite) {
        return x == null ? "-" : String.format(Locale.FRANCE, "%.1f", x) + (unite.isEmpty() ? "" : " " + unite);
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

    static String section(Section s) {
        return SECTIONS.get(s);
    }
}
