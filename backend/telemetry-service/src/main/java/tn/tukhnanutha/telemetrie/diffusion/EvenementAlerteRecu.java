package tn.tukhnanutha.telemetrie.diffusion;

import tn.tukhnanutha.telemetrie.domaine.Severite;

import java.time.Instant;

/**
 * Message du topic « alertes » publié par le service Alertes (record EvenementAlerte là-bas).
 * Seuls les champs utiles au statut sont lus.
 *
 * @param type NOUVELLE ou MISE_A_JOUR
 */
public record EvenementAlerteRecu(String type, Alerte alerte) {

    /** @param statut OUVERTE, ACQUITTEE, RESOLUE ou CLOTUREE */
    public record Alerte(Long id, String porteurCode, String metrique, Severite severite, String statut,
                         String message, Instant ouverteAt) {

        public boolean estActive() {
            return "OUVERTE".equals(statut) || "ACQUITTEE".equals(statut);
        }
    }
}
