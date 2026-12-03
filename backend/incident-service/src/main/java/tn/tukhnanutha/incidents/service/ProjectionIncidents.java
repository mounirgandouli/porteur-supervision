package tn.tukhnanutha.incidents.service;

import tn.tukhnanutha.incidents.domaine.PerimetreIncidents;
import tn.tukhnanutha.incidents.domaine.TypeEvenement;
import tn.tukhnanutha.incidents.dto.IncidentDto;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Ce qu'un périmètre donné voit d'un incident : vide si hors périmètre, sinon une copie restreinte. */
public final class ProjectionIncidents {

    private static final Set<TypeEvenement> TYPES_AVEC_TEXTE_ALERTE = Set.of(
            TypeEvenement.ALERTE_RATTACHEE, TypeEvenement.ALERTE_RESOLUE, TypeEvenement.ALERTE_REMPLACEE);

    private ProjectionIncidents() {
    }

    public static Optional<IncidentDto> projeter(IncidentDto incident, PerimetreIncidents perimetre) {
        if (!perimetre.voit(incident.metriques(), incident.techniciens())) {
            return Optional.empty();
        }
        if (perimetre.estComplet()) {
            return Optional.of(incident);
        }
        List<IncidentDto.AlerteIncidentDto> alertes = incident.alertes().stream()
                .filter(a -> perimetre.metriqueVisible(a.metrique()))
                .map(a -> perimetre.masqueIdentifiants()
                        ? new IncidentDto.AlerteIncidentDto(null, a.regleNom(), a.metrique(), a.severite(), a.type(),
                        a.statut(), a.message(), a.ouverteLe(), a.resolueLe(), null)
                        : a)
                .toList();
        Set<String> metriques = alertes.stream().map(IncidentDto.AlerteIncidentDto::metrique).filter(Objects::nonNull)
                .collect(Collectors.toCollection(TreeSet::new));
        List<IncidentDto.EvenementDto> evenements = incident.evenements();
        if (perimetre.masqueTextesAlertes()) {
            evenements = evenements.stream()
                    .filter(e -> !TYPES_AVEC_TEXTE_ALERTE.contains(e.type()))
                    .map(e -> e.type() == TypeEvenement.OUVERTURE
                            ? new IncidentDto.EvenementDto(e.instant(), e.type(), e.auteur(),
                            "Incident ouvert sur " + incident.porteurCode() + ".")
                            : e)
                    .toList();
        }
        return Optional.of(incident.avec(alertes, metriques, evenements));
    }
}
