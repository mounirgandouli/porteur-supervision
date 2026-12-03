package tn.tukhnanutha.utilisateurs.dto;

/**
 * Mot de passe temporaire, renvoyé une seule fois (création ou réinitialisation) pour être transmis à l'utilisateur.
 * Il n'est stocké nulle part ici ; Keycloak obligera à le changer à la première connexion.
 */
public record MotDePasseTemporaire(UtilisateurDto utilisateur, String motDePasseTemporaire) {
}
