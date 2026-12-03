package tn.tukhnanutha.incidents.kafka;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tn.tukhnanutha.incidents.domaine.Severite;
import tn.tukhnanutha.incidents.domaine.StatutAlerte;
import tn.tukhnanutha.incidents.domaine.TypeAlerte;

import java.time.Instant;

/**
 * Événement du service Campagnes (topic « campagnes », contrat dupliqué de EvenementInterruption) : un écran est éteint
 * pendant une campagne en cours. Seules les causes ECRAN_ETEINT et PANNE intéressent les incidents.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CampagneRecue(
        String type,
        Long interruptionId,
        String porteurCode,
        Long campagneId,
        String campagneTitre,
        String annonceur,
        String cause,
        Instant debut,
        Instant fin
) {
    public static final String DEBUT = "INTERRUPTION_DEBUT";
    public static final String FIN = "INTERRUPTION_FIN";
    public static final String METRIQUE_ECRAN = "ECRAN_ACTIF";

    /**
     * Alerte d'écran équivalente (identifiant négatif pour ne jamais croiser ceux du service Alertes), ou null si
     * l'événement ne concerne pas les incidents.
     */
    public AlerteRecue versAlerteRecue() {
        boolean cible = "ECRAN_ETEINT".equals(cause) || "PANNE".equals(cause);
        if (!cible || interruptionId == null || porteurCode == null || porteurCode.isBlank() || debut == null
                || (!DEBUT.equals(type) && !FIN.equals(type))) {
            return null;
        }
        boolean fini = FIN.equals(type);
        String mention = "Écran éteint pendant la campagne « " + (campagneTitre == null ? "?" : campagneTitre) + " »"
                + (annonceur == null || annonceur.isBlank() ? "" : " (annonceur " + annonceur + ")");
        return new AlerteRecue(-interruptionId, porteurCode, "Écran éteint pendant une campagne", METRIQUE_ECRAN,
                Severite.MAJEURE, fini ? StatutAlerte.RESOLUE : StatutAlerte.OUVERTE,
                mention.length() > 500 ? mention.substring(0, 500) : mention, debut, fini ? fin : null, TypeAlerte.REGLE);
    }
}
