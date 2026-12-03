package tn.tukhnanutha.incidents.domaine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Détermine les paliers de notification à émettre pour un incident à un instant donné. L'appelant fournit les paliers
 * déjà émis pour le cycle courant (réouverture = nouveau cycle) : chaque palier n'est émis qu'une fois par cycle.
 */
public final class PolitiqueEscalade {

    private PolitiqueEscalade() {
    }

    /** Personnes à prévenir pour un palier : un rôle et, pour un responsable de filiale, la filiale. */
    public record Cible(String role, String filiale) {
    }

    public static Cible cible(NiveauEscalade niveau) {
        return switch (niveau) {
            case RAPPEL -> new Cible("OPERATEUR", null);
            case ESCALADE_1 -> new Cible("RESPONSABLE_FILIALE", "TPOT");
            case ESCALADE_2 -> new Cible("DIRECTION", null);
        };
    }

    /** Instant du rappel : 2/3 du délai d'acquittement après le début du compte à rebours. */
    public static Instant instantRappel(Incident incident) {
        Duration delai = Duration.between(incident.getDebutSla(), incident.getEcheanceAcquittement());
        return incident.getDebutSla().plus(delai.multipliedBy(2).dividedBy(3));
    }

    public static List<NiveauEscalade> aEmettre(Incident incident, Instant maintenant) {
        Set<NiveauEscalade> dejaEmis = incident.paliersEmis();
        List<NiveauEscalade> resultat = new ArrayList<>();
        // Résolution proposée (alertes toutes résolues, aucune intervention en cours) : plus rien à escalader.
        if (!incident.getStatut().estActif() || incident.isResolutionProposee()) {
            return resultat;
        }
        boolean ouvert = incident.getStatut() == StatutIncident.OUVERT;
        boolean ackDepasse = maintenant.isAfter(incident.getEcheanceAcquittement());
        // Un rappel qui n'est pas parti (service arrêté, passage manqué) est rattrapé : il part, dans le même passage,
        // avec l'escalade 1 quand le délai d'acquittement est dépassé.
        if (ouvert && !maintenant.isBefore(instantRappel(incident)) && !dejaEmis.contains(NiveauEscalade.RAPPEL)) {
            resultat.add(NiveauEscalade.RAPPEL);
        }
        if (ouvert && ackDepasse && !dejaEmis.contains(NiveauEscalade.ESCALADE_1)) {
            resultat.add(NiveauEscalade.ESCALADE_1);
        }
        if (maintenant.isAfter(incident.getEcheanceResolution()) && !dejaEmis.contains(NiveauEscalade.ESCALADE_2)) {
            resultat.add(NiveauEscalade.ESCALADE_2);
        }
        return resultat;
    }
}
