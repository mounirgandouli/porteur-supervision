package tn.tukhnanutha.incidents.service;

import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.dto.IncidentDto;

/** Palier d'escalade qui vient d'être déclenché pour un incident (déjà enregistré dans l'incident). */
public record Declenchement(IncidentDto incident, NiveauEscalade niveau) {
}
