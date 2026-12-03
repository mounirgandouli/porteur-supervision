package tn.tukhnanutha.incidents.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tn.tukhnanutha.incidents.domaine.Priorite;

import java.time.Instant;
import java.util.Map;

/** Corps des requêtes et réponses annexes de l'API des incidents. */
public final class Demandes {

    private Demandes() {
    }

    public record Resolution(
            @NotBlank(message = "Le commentaire de résolution est obligatoire")
            @Size(min = 10, max = 2000, message = "Le commentaire de résolution doit comporter entre 10 et 2000 caractères")
            String commentaire) {
    }

    public record Resolvables(int nombre) {
    }

    public record ResolutionGroupee(int resolus) {
    }

    public record Commentaire(
            @NotBlank(message = "Le commentaire est obligatoire")
            @Size(max = 500, message = "Le commentaire ne doit pas dépasser 500 caractères")
            String texte) {
    }

    public record Sla(
            @Min(value = 1, message = "Le délai d'acquittement doit être d'au moins une minute") int acquittementMinutes,
            @Min(value = 1, message = "Le délai de résolution doit être d'au moins une minute") int resolutionMinutes) {
    }

    public record SlaPriorite(Priorite priorite, int acquittementMinutes, int resolutionMinutes) {
    }

    /**
     * Compteurs du bandeau : incidents actifs, à acquitter, en retard (échéance dépassée), résolutions proposées.
     */
    public record Synthese(long actifs, long aAcquitter, long enRetard, long resolutionsProposees,
                           Map<Priorite, Long> actifsParPriorite, Instant heureServeur) {
    }

    /**
     * Message de la file personnelle /user/queue/incidents : type INCIDENT (création ou changement), RAPPEL,
     * ESCALADE_1 ou ESCALADE_2 (notifications d'escalade).
     */
    public record MessageIncident(String type, IncidentDto incident, String message) {
    }
}
