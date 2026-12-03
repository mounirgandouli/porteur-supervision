package tn.tukhnanutha.incidents.dto;

import tn.tukhnanutha.incidents.domaine.AlerteIncident;
import tn.tukhnanutha.incidents.domaine.EvenementIncident;
import tn.tukhnanutha.incidents.domaine.Incident;
import tn.tukhnanutha.incidents.domaine.InterventionLiee;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.domaine.Priorite;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.StatutIncident;
import tn.tukhnanutha.incidents.domaine.StatutIntervention;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;
import tn.tukhnanutha.incidents.domaine.TypeEvenement;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Incident tel qu'exposé par l'API et publié sur le topic Kafka « incidents ».
 *
 * @param restantAcquittementS secondes avant l'échéance d'acquittement (négatif = dépassé), null si déjà acquitté ou terminé
 * @param restantResolutionS   secondes avant l'échéance de résolution (négatif = dépassé), null si résolu ou clôturé
 * @param heureServeur         instant de calcul des compteurs : l'interface décompte à partir de là
 */
public record IncidentDto(
        Long id,
        String numero,
        String porteurCode,
        StatutIncident statut,
        Priorite priorite,
        Instant creeLe,
        Instant debutSla,
        Instant echeanceAcquittement,
        Instant echeanceResolution,
        Instant acquitteLe,
        String acquittePar,
        Instant resoluLe,
        String resoluPar,
        String commentaireResolution,
        Instant clotureLe,
        int reouvertures,
        boolean resolutionProposee,
        /** Acquittement (resp. résolution) fait après son échéance, tous cycles confondus (statistiques SLA). */
        boolean acquittementManque,
        boolean resolutionManquee,
        Boolean slaAcquittementRespecte,
        Boolean slaResolutionRespecte,
        Long restantAcquittementS,
        Long restantResolutionS,
        NiveauEscalade escaladeMax,
        /** Escalade du cycle en cours (une réouverture repart de zéro) : celle que l'écran affiche. */
        NiveauEscalade escaladeCycle,
        Set<String> metriques,
        Set<String> techniciens,
        List<AlerteIncidentDto> alertes,
        List<InterventionLieeDto> interventions,
        List<EvenementDto> evenements,
        Instant heureServeur
) {
    public static IncidentDto depuis(Incident i, Instant maintenant) {
        return new IncidentDto(i.getId(), i.getNumero(), i.getPorteurCode(), i.getStatut(), i.getPriorite(),
                i.getCreeLe(), i.getDebutSla(), i.getEcheanceAcquittement(), i.getEcheanceResolution(),
                i.getAcquitteLe(), i.getAcquittePar(), i.getResoluLe(), i.getResoluPar(), i.getCommentaireResolution(),
                i.getClotureLe(), i.getReouvertures(), i.isResolutionProposee(), i.isAcquittementManque(), i.isResolutionManquee(),
                i.slaAcquittementRespecte(maintenant), i.slaResolutionRespecte(maintenant),
                i.restantAcquittementSecondes(maintenant), i.restantResolutionSecondes(maintenant),
                i.escaladeMax(), i.escaladeDuCycle(),
                i.getAlertes().stream().map(AlerteIncident::getMetrique).filter(Objects::nonNull)
                        .collect(java.util.stream.Collectors.toCollection(TreeSet::new)),
                i.getInterventions().stream().map(InterventionLiee::getTechnicien).filter(Objects::nonNull)
                        .collect(java.util.stream.Collectors.toCollection(TreeSet::new)),
                i.getAlertes().stream().map(AlerteIncidentDto::depuis).toList(),
                i.getInterventions().stream().map(InterventionLieeDto::depuis).toList(),
                i.getEvenements().stream().map(EvenementDto::depuis).toList(),
                maintenant);
    }

    /** Copie dont la liste d'alertes, les métriques et la chronologie sont remplacées (vue restreinte d'un périmètre). */
    public IncidentDto avec(List<AlerteIncidentDto> alertes, Set<String> metriques, List<EvenementDto> evenements) {
        return new IncidentDto(id, numero, porteurCode, statut, priorite, creeLe, debutSla, echeanceAcquittement,
                echeanceResolution, acquitteLe, acquittePar, resoluLe, resoluPar, commentaireResolution, clotureLe,
                reouvertures, resolutionProposee, acquittementManque, resolutionManquee, slaAcquittementRespecte, slaResolutionRespecte, restantAcquittementS,
                restantResolutionS, escaladeMax, escaladeCycle, metriques, techniciens, alertes, interventions, evenements, heureServeur);
    }

    public record AlerteIncidentDto(Long alerteId, String regleNom, String metrique, Severite severite, TypeAlerte type,
                                    StatutAlerte statut, String message, Instant ouverteLe, Instant resolueLe,
                                    Long remplaceeParAlerteId) {
        static AlerteIncidentDto depuis(AlerteIncident a) {
            return new AlerteIncidentDto(a.getAlerteId(), a.getRegleNom(), a.getMetrique(), a.getSeverite(), a.getType(),
                    a.getStatut(), a.getMessage(), a.getOuverteLe(), a.getResolueLe(), a.getRemplaceeParAlerteId());
        }
    }

    public record InterventionLieeDto(Long interventionId, String technicien, StatutIntervention statut) {
        static InterventionLieeDto depuis(InterventionLiee i) {
            return new InterventionLieeDto(i.getInterventionId(), i.getTechnicien(), i.getStatut());
        }
    }

    public record EvenementDto(Instant instant, TypeEvenement type, String auteur, String detail) {
        static EvenementDto depuis(EvenementIncident e) {
            return new EvenementDto(e.instant(), e.type(), e.auteur(), e.detail());
        }
    }
}
