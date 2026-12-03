package tn.tukhnanutha.interventions.domaine;

import java.util.Set;

/**
 * Interventions qu'un utilisateur a le droit de voir (sans Spring : la règle se teste unitairement).
 * <ul>
 *   <li>ADMIN, OPERATEUR, DIRECTION : toutes ;</li>
 *   <li>TECHNICIEN : celles qui lui sont assignées ;</li>
 *   <li>RESPONSABLE_FILIALE : celles liées à une alerte d'une métrique de sa filiale (comme les alertes elles-mêmes) ;
 *       une intervention sans alerte ne relève d'aucune filiale.</li>
 * </ul>
 *
 * @param technicien identifiant du technicien, ou null
 * @param metriques  métriques d'alerte visibles, ou null ; tout est null = aucune restriction
 */
public record PerimetreInterventions(boolean tout, String technicien, Set<String> metriques) {

    public static final PerimetreInterventions TOUT = new PerimetreInterventions(true, null, null);
    public static final PerimetreInterventions AUCUNE = new PerimetreInterventions(false, null, Set.of());

    public static PerimetreInterventions technicien(String identifiant) {
        return new PerimetreInterventions(false, identifiant, null);
    }

    public static PerimetreInterventions filiale(Filiale filiale) {
        if (filiale.voitTout()) {
            return TOUT;
        }
        return new PerimetreInterventions(false, null, filiale.metriques());
    }

    public boolean inclut(Intervention i) {
        if (tout) {
            return true;
        }
        if (technicien != null) {
            return technicien.equals(i.getTechnicien());
        }
        return metriques != null && ((i.getAlerteMetrique() != null && metriques.contains(i.getAlerteMetrique()))
                || i.getDomainesControle().stream().anyMatch(d -> d.visiblePour(metriques)));
    }

    /** Un équipement sans contrôle visible reste lisible par son domaine (responsable de filiale) ou pour tous. */
    public boolean inclutDomaine(DomaineControle domaine) {
        return tout || (technicien == null && metriques != null && domaine.visiblePour(metriques));
    }
}
