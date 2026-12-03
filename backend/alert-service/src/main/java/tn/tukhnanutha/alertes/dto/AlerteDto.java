package tn.tukhnanutha.alertes.dto;

import tn.tukhnanutha.alertes.domaine.Alerte;
import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.domaine.Severite;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;
import tn.tukhnanutha.alertes.domaine.TypeAlerte;

import java.time.Instant;

/** Alerte telle qu'exposée par l'API, le WebSocket et le topic Kafka « alertes ». */
public record AlerteDto(
        Long id,
        String porteurCode,
        Long regleId,
        String regleNom,
        Metrique metrique,
        Severite severite,
        StatutAlerte statut,
        String message,
        double valeurDeclenchement,
        double derniereValeur,
        Instant ouverteAt,
        Instant acquitteeAt,
        Instant resolueAt,
        Instant clotureeAt,
        boolean resolutionAutomatique,
        String commentaireResolution,
        /** Intervention terminée sur ce problème (BF7), ou null. */
        Long interventionId,
        /** REGLE, ou PREDICTION pour une alerte préventive de l'IA (BF8, regleId 0). */
        TypeAlerte type
) {
    public static AlerteDto depuis(Alerte a) {
        return new AlerteDto(a.getId(), a.getPorteurCode(), a.getRegleId(), a.getRegleNom(), a.getMetrique(),
                a.getSeverite(), a.getStatut(), a.getMessage(), a.getValeurDeclenchement(), a.getDerniereValeur(),
                a.getOuverteAt(), a.getAcquitteeAt(), a.getResolueAt(), a.getClotureeAt(),
                a.isResolutionAutomatique(), a.getCommentaireResolution(), a.getInterventionId(), a.getType());
    }
}
