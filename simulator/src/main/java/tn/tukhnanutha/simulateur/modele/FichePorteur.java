package tn.tukhnanutha.simulateur.modele;

/**
 * Porteur tel que renvoyé par GET /api/parc/porteurs (seuls les champs utiles au simulateur).
 *
 * @param statut PLANIFIE, EN_SERVICE, EN_MAINTENANCE ou RETIRE
 */
public record FichePorteur(
        String code,
        TypePorteur type,
        String ville,
        double latitude,
        double longitude,
        String statut
) {
    /** Un Porteur retiré n'émet plus ; un Porteur planifié est simulé comme s'il venait d'être installé. */
    public boolean estSimule() {
        return !"RETIRE".equals(statut);
    }
}
