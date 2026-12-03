package tn.tukhnanutha.utilisateurs.domaine;

/**
 * Rôles que la page Utilisateurs peut attribuer : les seuls rôles métier du realm.
 * Un compte n'a qu'un rôle métier ; les rôles techniques (SIMULATEUR, rôles d'administration de Keycloak)
 * ne passent jamais par ce service.
 */
public enum RoleMetier {
    ADMIN,
    OPERATEUR,
    RESPONSABLE_FILIALE,
    TECHNICIEN,
    DIRECTION;

    public boolean exigeFiliale() {
        return this == RESPONSABLE_FILIALE;
    }
}
