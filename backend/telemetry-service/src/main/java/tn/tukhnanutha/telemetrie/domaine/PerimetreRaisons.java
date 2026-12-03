package tn.tukhnanutha.telemetrie.domaine;

import java.util.List;
import java.util.Set;

/**
 * Raisons qu'un utilisateur a le droit de voir dans la supervision, comme pour les alertes :
 * un responsable de filiale ne voit que celles des métriques de sa filiale. Sans dépendance à Spring.
 *
 * @param metriques métriques visibles ; null = toutes (pas de restriction)
 */
public record PerimetreRaisons(Set<String> metriques) {

    public static final PerimetreRaisons TOUT = new PerimetreRaisons(null);
    public static final PerimetreRaisons AUCUNE = new PerimetreRaisons(Set.of());

    public static PerimetreRaisons filiale(Filiale filiale) {
        return filiale.voitTout() ? TOUT : new PerimetreRaisons(filiale.metriques());
    }

    public boolean estComplet() {
        return metriques == null;
    }

    public boolean inclut(String metrique) {
        return metriques == null || metriques.contains(metrique);
    }

    /**
     * Raisons à montrer pour un Porteur. Les raisons stockées ne disent plus de quelle métrique elles viennent :
     * pour un périmètre restreint, on les reconstruit depuis les alertes actives du Porteur.
     * Un Porteur HORS_LIGNE garde sa raison (« Aucun signal… ») seulement si la métrique hors ligne est visible.
     *
     * @param raisonsStockees raisons calculées pour tous (Porteur.listeRaisons())
     * @param alertesActives  alertes OUVERTE ou ACQUITTEE du Porteur
     */
    public List<String> filtrer(StatutPorteur statut, List<String> raisonsStockees, List<AlerteActive> alertesActives) {
        if (estComplet()) {
            return raisonsStockees;
        }
        if (statut == StatutPorteur.HORS_LIGNE) {
            return inclut(AlerteActive.METRIQUE_HORS_LIGNE) ? raisonsStockees : List.of();
        }
        return EvaluateurStatut.raisons(alertesActives.stream().filter(a -> inclut(a.getMetrique())).toList());
    }
}
