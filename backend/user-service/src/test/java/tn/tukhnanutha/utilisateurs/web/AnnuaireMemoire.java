package tn.tukhnanutha.utilisateurs.web;

import tn.tukhnanutha.utilisateurs.annuaire.Annuaire;
import tn.tukhnanutha.utilisateurs.domaine.Compte;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.OperationRefuseeException;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Remplace Keycloak dans les tests d'API : comptes en mémoire, mots de passe temporaires retenus. */
class AnnuaireMemoire implements Annuaire {

    final Map<String, Compte> comptes = new LinkedHashMap<>();
    final Map<String, String> motsDePasseTemporaires = new LinkedHashMap<>();
    private int suivant = 1;
    /** Si renseignée, chaque appel la lève : simule Keycloak qui refuse (403) ou ne répond pas. */
    volatile RuntimeException panne;

    synchronized void vider() {
        panne = null;
        comptes.clear();
        motsDePasseTemporaires.clear();
        suivant = 1;
    }

    synchronized void ajouter(String id, String identifiant, RoleMetier role, Filiale filiale) {
        comptes.put(id, new Compte(id, identifiant, "Prénom", "Nom", identifiant + "@demo.tn", true, role, filiale,
                Instant.parse("2026-10-30T09:00:00Z")));
    }

    @Override
    public synchronized List<Compte> lister() {
        if (panne != null) {
            throw panne;
        }
        return new ArrayList<>(comptes.values());
    }

    @Override
    public synchronized Optional<Compte> trouver(String id) {
        return Optional.ofNullable(comptes.get(id));
    }

    @Override
    public synchronized String creer(String identifiant, String prenom, String nom, String email, RoleMetier role,
                                     Filiale filiale, String motDePasseTemporaire) {
        if (panne != null) {
            throw panne;
        }
        if (comptes.values().stream().anyMatch(c -> c.identifiant().equals(identifiant) || c.email().equals(email))) {
            throw new OperationRefuseeException("L'identifiant ou l'email est déjà utilisé");
        }
        String id = "id-" + suivant++;
        comptes.put(id, new Compte(id, identifiant, prenom, nom, email, true, role, filiale, Instant.now()));
        motsDePasseTemporaires.put(id, motDePasseTemporaire);
        return id;
    }

    @Override
    public synchronized void changerRole(String id, RoleMetier role, Filiale filiale) {
        Compte c = comptes.get(id);
        comptes.put(id, new Compte(id, c.identifiant(), c.prenom(), c.nom(), c.email(), c.actif(), role, filiale, c.creeLe()));
    }

    @Override
    public synchronized void activer(String id, boolean actif) {
        Compte c = comptes.get(id);
        comptes.put(id, new Compte(id, c.identifiant(), c.prenom(), c.nom(), c.email(), actif, c.role(), c.filiale(), c.creeLe()));
    }

    @Override
    public synchronized void definirMotDePasseTemporaire(String id, String motDePasse) {
        motsDePasseTemporaires.put(id, motDePasse);
    }
}
