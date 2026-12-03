package tn.tukhnanutha.utilisateurs.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tn.tukhnanutha.utilisateurs.annuaire.Annuaire;
import tn.tukhnanutha.utilisateurs.domaine.Compte;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.GenerateurMotDePasse;
import tn.tukhnanutha.utilisateurs.domaine.RegleCompte;
import tn.tukhnanutha.utilisateurs.dto.DestinataireDto;
import tn.tukhnanutha.utilisateurs.dto.ModificationRole;
import tn.tukhnanutha.utilisateurs.dto.MotDePasseTemporaire;
import tn.tukhnanutha.utilisateurs.dto.NouvelUtilisateur;
import tn.tukhnanutha.utilisateurs.dto.TechnicienDto;
import tn.tukhnanutha.utilisateurs.dto.UtilisateurDto;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Gestion des comptes (BF1), réservée à l'ADMIN. Keycloak fait foi : rien n'est stocké ici.
 * Pas de suppression : un compte est désactivé, son historique (acquittements…) reste attribuable.
 *
 * @see RegleCompte pour les règles (filiale du responsable, pas d'auto-désactivation ni d'auto-rétrogradation)
 */
@Service
public class UtilisateurService {

    private static final Logger log = LoggerFactory.getLogger(UtilisateurService.class);

    private final Annuaire annuaire;
    private final GenerateurMotDePasse generateur;

    public UtilisateurService(Annuaire annuaire, GenerateurMotDePasse generateur) {
        this.annuaire = annuaire;
        this.generateur = generateur;
    }

    public List<UtilisateurDto> lister() {
        return annuaire.lister().stream()
                .sorted(Comparator.comparing(Compte::identifiant))
                .map(UtilisateurDto::depuis)
                .toList();
    }

    /** Comptes actifs ayant le rôle TECHNICIEN : ceux à qui l'on peut assigner une intervention (BF7). */
    public List<TechnicienDto> techniciens() {
        return annuaire.lister().stream()
                .filter(c -> c.actif() && c.role() == RoleMetier.TECHNICIEN)
                .sorted(Comparator.comparing(Compte::identifiant))
                .map(TechnicienDto::depuis)
                .toList();
    }

    /**
     * Comptes actifs ayant ce rôle (et cette filiale si elle est donnée) et une adresse e-mail : les personnes à
     * prévenir lors d'une escalade d'incident (BF11).
     */
    public List<DestinataireDto> destinataires(RoleMetier role, Filiale filiale) {
        return annuaire.lister().stream()
                .filter(c -> c.actif() && c.role() == role)
                .filter(c -> filiale == null || c.filiale() == filiale)
                .filter(c -> c.email() != null && !c.email().isBlank())
                .sorted(Comparator.comparing(Compte::identifiant))
                .map(DestinataireDto::depuis)
                .toList();
    }

    public MotDePasseTemporaire creer(NouvelUtilisateur d, String acteur) {
        Filiale filiale = RegleCompte.filialePour(d.role(), d.filiale());
        String identifiant = d.identifiant().trim().toLowerCase(Locale.ROOT);
        String motDePasse = generateur.generer();
        String id = annuaire.creer(identifiant, d.prenom().trim(), d.nom().trim(), d.email().trim(), d.role(),
                filiale, motDePasse);
        log.info("Compte {} créé par {} (rôle {}{})", identifiant, acteur, d.role(), filiale == null ? "" : ", " + filiale);
        return new MotDePasseTemporaire(UtilisateurDto.depuis(charger(id)), motDePasse);
    }

    /** @param acteurId identifiant Keycloak de l'administrateur connecté (claim « sub ») */
    public UtilisateurDto modifierRole(String id, ModificationRole d, String acteurId, String acteur) {
        Compte compte = charger(id);
        RegleCompte.verifierChangementDeRole(acteurId, id, d.role());
        Filiale filiale = RegleCompte.filialePour(d.role(), d.filiale());
        annuaire.changerRole(id, d.role(), filiale);
        log.info("Compte {} : rôle {} -> {}{} (par {})", compte.identifiant(), compte.role(), d.role(),
                filiale == null ? "" : ", " + filiale, acteur);
        return UtilisateurDto.depuis(charger(id));
    }

    public UtilisateurDto desactiver(String id, String acteurId, String acteur) {
        Compte compte = charger(id);
        RegleCompte.verifierDesactivation(acteurId, id);
        annuaire.activer(id, false);
        log.info("Compte {} désactivé par {}", compte.identifiant(), acteur);
        return UtilisateurDto.depuis(charger(id));
    }

    public UtilisateurDto reactiver(String id, String acteur) {
        Compte compte = charger(id);
        annuaire.activer(id, true);
        log.info("Compte {} réactivé par {}", compte.identifiant(), acteur);
        return UtilisateurDto.depuis(charger(id));
    }

    public MotDePasseTemporaire reinitialiserMotDePasse(String id, String acteur) {
        Compte compte = charger(id);
        String motDePasse = generateur.generer();
        annuaire.definirMotDePasseTemporaire(id, motDePasse);
        log.info("Mot de passe de {} réinitialisé par {} (temporaire)", compte.identifiant(), acteur);
        return new MotDePasseTemporaire(UtilisateurDto.depuis(compte), motDePasse);
    }

    private Compte charger(String id) {
        return annuaire.trouver(id).orElseThrow(() -> new UtilisateurIntrouvableException(id));
    }
}
