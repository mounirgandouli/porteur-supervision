package tn.tukhnanutha.rapports.stockage;

import java.time.Instant;
import java.time.LocalDate;

/** Ligne de l'historique des rapports hebdomadaires, sans les fichiers. */
public record ResumeRapportHebdo(Long id, String filiale, LocalDate debut, LocalDate fin, Instant genereLe) {
}
