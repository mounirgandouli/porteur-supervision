package tn.tukhnanutha.utilisateurs.domaine;

/** Règles de gestion des comptes, sans dépendance à Spring. */
public final class RegleCompte {

    private RegleCompte() {
    }

    /**
     * Un responsable a exactement une filiale ; les autres rôles n'en ont pas.
     *
     * @return la filiale à enregistrer (null hors responsable)
     */
    public static Filiale filialePour(RoleMetier role, Filiale filiale) {
        if (role.exigeFiliale() && filiale == null) {
            throw new OperationRefuseeException("Un responsable de filiale doit avoir une filiale");
        }
        return role.exigeFiliale() ? filiale : null;
    }

    /** Un administrateur ne se retire pas son propre rôle : il resterait toujours au moins un ADMIN. */
    public static void verifierChangementDeRole(String acteurId, String compteId, RoleMetier nouveauRole) {
        if (acteurId.equals(compteId) && nouveauRole != RoleMetier.ADMIN) {
            throw new OperationRefuseeException("Vous ne pouvez pas retirer votre propre rôle ADMIN");
        }
    }

    /** Un administrateur ne se désactive pas lui-même (il perdrait l'accès à cette page). */
    public static void verifierDesactivation(String acteurId, String compteId) {
        if (acteurId.equals(compteId)) {
            throw new OperationRefuseeException("Vous ne pouvez pas désactiver votre propre compte");
        }
    }
}
