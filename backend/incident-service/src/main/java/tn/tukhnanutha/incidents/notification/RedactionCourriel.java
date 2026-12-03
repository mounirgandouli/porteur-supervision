package tn.tukhnanutha.incidents.notification;

import tn.tukhnanutha.incidents.domaine.Incident;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.dto.IncidentDto;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Texte (au vouvoiement) des notifications d'escalade : e-mail et message de l'interface. Sans dépendance à Spring. */
public final class RedactionCourriel {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE);

    public record Courriel(String sujet, String corps) {
    }

    private RedactionCourriel() {
    }

    public static Courriel rediger(IncidentDto i, NiveauEscalade niveau, Instant maintenant, ZoneId fuseau, String urlInterface) {
        String priorite = Incident.libelle(i.priorite());
        String sujet = switch (niveau) {
            case RAPPEL -> "[Supervision] Rappel — incident %s (%s) à acquitter sur %s";
            case ESCALADE_1 -> "[Supervision] Escalade niveau 1 — incident %s (%s) non acquitté sur %s";
            case ESCALADE_2 -> "[Supervision] Escalade niveau 2 — incident %s (%s) non résolu sur %s";
        };
        sujet = String.format(sujet, i.numero(), priorite, i.porteurCode());

        StringBuilder c = new StringBuilder("Bonjour,\n\n");
        c.append(switch (niveau) {
            case RAPPEL -> "Vous recevez ce rappel car l'incident " + i.numero() + " n'a pas encore été acquitté : "
                    + "les deux tiers du délai d'acquittement sont écoulés.";
            case ESCALADE_1 -> "L'incident " + i.numero() + " n'a pas été acquitté dans le délai prévu (SLA). "
                    + "Vous recevez cette escalade en tant que responsable de l'exploitation (TPOT) : merci de le prendre "
                    + "en charge ou de vous assurer qu'un opérateur le fait.";
            case ESCALADE_2 -> "L'incident " + i.numero() + " n'est pas résolu dans le délai prévu (SLA). "
                    + "Vous recevez cette escalade en tant que membre de la Direction.";
        }).append("\n\n");
        c.append("Incident : ").append(i.numero()).append('\n');
        c.append("Porteur : ").append(i.porteurCode()).append('\n');
        c.append("Priorité : ").append(priorite).append('\n');
        c.append("Statut : ").append(Incident.libelleStatut(i.statut())).append('\n');
        c.append("Ouvert le : ").append(formater(i.creeLe(), fuseau)).append('\n');
        c.append("Échéance d'acquittement : ").append(formater(i.echeanceAcquittement(), fuseau))
                .append(precision(i.echeanceAcquittement(), maintenant)).append('\n');
        c.append("Échéance de résolution : ").append(formater(i.echeanceResolution(), fuseau))
                .append(precision(i.echeanceResolution(), maintenant)).append('\n');
        c.append("\nAlertes :\n");
        i.alertes().stream().filter(a -> a.remplaceeParAlerteId() == null).forEach(a ->
                c.append(" - ").append(a.message()).append(" (").append(libelleMetrique(a.metrique())).append(")\n"));
        c.append("\nOuvrir l'incident : ").append(urlInterface.replaceAll("/+$", "")).append("/incidents/").append(i.id()).append('\n');
        c.append("\nCeci est un message automatique de la plateforme de supervision des Porteurs.\n");
        return new Courriel(sujet, c.toString());
    }

    /** Phrase affichée dans l'interface (notification temps réel). */
    public static String messageInterface(IncidentDto i, NiveauEscalade niveau) {
        String sujet = i.numero() + " (" + Incident.libelle(i.priorite()) + ") sur " + i.porteurCode();
        return switch (niveau) {
            case RAPPEL -> "Rappel : l'incident " + sujet + " n'est pas encore acquitté.";
            case ESCALADE_1 -> "Escalade niveau 1 : l'incident " + sujet + " n'a pas été acquitté dans le délai.";
            case ESCALADE_2 -> "Escalade niveau 2 : l'incident " + sujet + " n'est pas résolu dans le délai.";
        };
    }

    private static String formater(Instant instant, ZoneId fuseau) {
        return instant == null ? "—" : DATE.format(instant.atZone(fuseau));
    }

    private static String precision(Instant echeance, Instant maintenant) {
        if (echeance == null) {
            return "";
        }
        Duration ecart = Duration.between(maintenant, echeance);
        return ecart.isNegative() ? " (dépassée de " + duree(ecart.negated()) + ")" : " (dans " + duree(ecart) + ")";
    }

    static String duree(Duration d) {
        long minutes = d.toMinutes();
        if (minutes < 1) {
            return "moins d'une minute";
        }
        if (minutes < 60) {
            return minutes + " min";
        }
        long reste = minutes % 60;
        return (minutes / 60) + " h" + (reste == 0 ? "" : String.format(" %02d", reste));
    }

    static String libelleMetrique(String metrique) {
        if (metrique == null) {
            return "Autre";
        }
        return switch (metrique) {
            case "BATTERIE_PCT" -> "Batterie";
            case "DEBIT_MBPS" -> "Débit";
            case "CONSOMMATION_W" -> "Consommation";
            case "TEMPERATURE_C" -> "Température";
            case "UTILISATEURS_WIFI" -> "Utilisateurs Wi-Fi";
            case "ECRAN_ACTIF" -> "Écran";
            case "HORS_LIGNE" -> "Réseau";
            default -> metrique;
        };
    }
}
