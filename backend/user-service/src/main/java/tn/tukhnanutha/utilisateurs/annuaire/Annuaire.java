package tn.tukhnanutha.utilisateurs.annuaire;

import tn.tukhnanutha.utilisateurs.domaine.Compte;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

import java.util.List;
import java.util.Optional;

/**
 * Annuaire des comptes : Keycloak en production (AnnuaireKeycloak), une doublure en mémoire dans les tests d'API.
 * Les erreurs de communication remontent en RestClientException.
 */
public interface Annuaire {

    /** Comptes des personnes (sans les comptes de service). */
    List<Compte> lister();

    Optional<Compte> trouver(String id);

    /**
     * @return l'identifiant Keycloak du compte créé
     * @throws tn.tukhnanutha.utilisateurs.domaine.OperationRefuseeException si l'identifiant ou l'email est déjà pris
     */
    String creer(String identifiant, String prenom, String nom, String email, RoleMetier role, Filiale filiale,
                 String motDePasseTemporaire);

    /** Remplace le rôle métier (les autres rôles du compte ne sont pas touchés) et la filiale. */
    void changerRole(String id, RoleMetier role, Filiale filiale);

    void activer(String id, boolean actif);

    /** Le mot de passe devra être changé à la prochaine connexion. */
    void definirMotDePasseTemporaire(String id, String motDePasse);
}
