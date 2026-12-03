package tn.tukhnanutha.incidents.domaine;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.time.Instant;

/** Palier de notification déjà déclenché, pour un cycle d'ouverture donné (0 = ouverture initiale). */
@Embeddable
public record Escalade(int cycleOuverture, @Enumerated(EnumType.STRING) NiveauEscalade niveau, Instant declencheeLe) {
}
