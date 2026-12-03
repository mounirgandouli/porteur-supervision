package tn.tukhnanutha.campagnes.commande;

import java.util.Optional;

/** Envoi des changements de contenu d'écran par le service Commandes (MQTT vers le Porteur). */
public interface EnvoiCommandes {

    /** Commande créée côté Commandes. */
    record CommandeEnvoyee(long id, String statut) {
    }

    /** Refus définitif (HTTP 4xx : Porteur hors ligne, en maintenance, etc.) : le motif est affichable. */
    class CommandeRefuseeException extends RuntimeException {
        public CommandeRefuseeException(String message) {
            super(message);
        }
    }

    /** Service Commandes ou Keycloak injoignable : nouvel essai plus tard. */
    class CommandesIndisponiblesException extends RuntimeException {
        public CommandesIndisponiblesException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    CommandeEnvoyee changerContenu(String porteurCode, String contenuId);

    /** Statut courant d'une commande (EN_ATTENTE, ENVOYEE, ACCUSEE, EXECUTEE, ECHOUEE, EXPIREE), vide si inconnue. */
    Optional<String> statut(long commandeId);
}
