package tn.tukhnanutha.incidents.kafka;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tn.tukhnanutha.incidents.domaine.AlerteIncident;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;

import java.time.Instant;

/**
 * Sous-ensemble de l'alerte publiée par le service Alertes sur le topic « alertes » (alert-service : AlerteDto).
 * Toute modification de ce contrat doit être faite des deux côtés.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AlerteRecue(
        Long id,
        String porteurCode,
        String regleNom,
        String metrique,
        Severite severite,
        StatutAlerte statut,
        String message,
        Instant ouverteAt,
        Instant resolueAt,
        /** Absent des anciennes alertes : REGLE. */
        TypeAlerte type
) {
    /** Alerte exploitable, ou null si l'identifiant, le Porteur, le statut ou la date d'ouverture manquent. */
    public AlerteIncident versAlerteIncident() {
        if (id == null || porteurCode == null || porteurCode.isBlank() || statut == null || ouverteAt == null) {
            return null;
        }
        return new AlerteIncident(id, tronquer(regleNom, 120), tronquer(metrique, 32),
                severite == null ? Severite.MINEURE : severite, type == null ? TypeAlerte.REGLE : type, statut,
                tronquer(message, 500), ouverteAt, resolueAt);
    }

    private static String tronquer(String texte, int max) {
        return texte == null || texte.length() <= max ? texte : texte.substring(0, max);
    }
}
