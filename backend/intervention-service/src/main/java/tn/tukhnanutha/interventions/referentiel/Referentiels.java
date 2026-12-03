package tn.tukhnanutha.interventions.referentiel;

import tn.tukhnanutha.interventions.domaine.StatutParc;

import java.util.List;
import java.util.Optional;

/**
 * Ce que le service vérifie chez les autres, avec le jeton de l'utilisateur (chacun applique ses propres droits) :
 * techniciens (service Utilisateurs, depuis Keycloak), alertes et commandes liées.
 */
public interface Referentiels {

    /** Fiche du Porteur au service Parc ; vide s'il n'y est pas enregistré. */
    Optional<FicheParc> porteur(String code, String jeton);

    /** Comptes actifs ayant le rôle TECHNICIEN. */
    List<Technicien> techniciens(String jeton);

    /** @return vide si l'alerte n'existe pas */
    Optional<AlerteLiee> alerte(Long id, String jeton);

    /** @return vide si la commande n'existe pas */
    Optional<CommandeLiee> commande(Long id, String jeton);

    record Technicien(String id, String identifiant, String nom) {
    }

    /** Sous-ensemble de la fiche du service Parc (GET /api/parc/porteurs/{code}). */
    record FicheParc(String code, StatutParc statut, String type) {
        public FicheParc(String code, StatutParc statut) {
            this(code, statut, null);
        }
    }

    /** Sous-ensemble de l'AlerteDto du service Alertes. */
    record AlerteLiee(Long id, String porteurCode, String metrique, String message, String statut, String type) {
        /** Ancienne forme sans type : une alerte de règle. */
        public AlerteLiee(Long id, String porteurCode, String metrique, String message, String statut) {
            this(id, porteurCode, metrique, message, statut, "REGLE");
        }

        public boolean preventive() {
            return "PREDICTION".equals(type);
        }
    }

    /** Sous-ensemble de la CommandeDto du service Commandes. */
    record CommandeLiee(Long id, String porteurCode, String type, String statut, String message) {
    }
}
