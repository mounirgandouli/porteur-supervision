package tn.tukhnanutha.incidents.domaine;

/**
 * Règle de regroupement validée : toutes les alertes d'un Porteur vont dans son dernier incident tant qu'il n'est pas
 * résolu (aucune limite de durée) ; une alerte active qui arrive sur un incident résolu, pas encore clôturé, le rouvre ;
 * après la clôture, ou sans incident, une alerte active ouvre un nouvel incident.
 */
public final class Regroupement {

    private Regroupement() {
    }

    /**
     * @param dernierIncident dernier incident du Porteur (le plus récent), ou null
     * @param alerte          alerte reçue
     */
    public static DecisionRegroupement decider(Incident dernierIncident, AlerteIncident alerte) {
        boolean accueillant = dernierIncident != null && dernierIncident.getStatut() != StatutIncident.CLOTURE;
        if (accueillant && dernierIncident.contient(alerte.getAlerteId())) {
            // rejeu ou changement d'état d'une alerte déjà connue : jamais de réouverture
            return DecisionRegroupement.RATTACHER;
        }
        if (!alerte.estActive()) {
            return accueillant ? DecisionRegroupement.RATTACHER : DecisionRegroupement.IGNORER;
        }
        // Alerte ouverte avant la résolution du dernier incident (rejeu, retard) : jamais de réouverture ni de nouvel incident.
        boolean anterieure = dernierIncident != null && dernierIncident.getResoluLe() != null
                && alerte.getOuverteLe() != null && alerte.getOuverteLe().isBefore(dernierIncident.getResoluLe());
        if (anterieure && dernierIncident.getStatut() == StatutIncident.CLOTURE) {
            return DecisionRegroupement.IGNORER;
        }
        if (!accueillant) {
            return DecisionRegroupement.CREER;
        }
        return dernierIncident.getStatut() == StatutIncident.RESOLU
                ? DecisionRegroupement.ROUVRIR : DecisionRegroupement.RATTACHER;
    }
}
