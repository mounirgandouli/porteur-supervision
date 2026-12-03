package tn.tukhnanutha.alertes.domaine;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * Alertes qu'un utilisateur a le droit de voir, exprimées par métriques.
 * Sans dépendance à Spring : la règle « telle filiale voit telles alertes » se teste unitairement.
 *
 * @param metriques métriques visibles ; null = toutes (pas de restriction)
 */
public record PerimetreAlertes(Set<Metrique> metriques) {

    public static final PerimetreAlertes TOUT = new PerimetreAlertes(null);
    public static final PerimetreAlertes AUCUNE = new PerimetreAlertes(Set.of());

    /** Un responsable ne voit que les alertes des métriques rattachées à sa filiale. */
    public static PerimetreAlertes filiale(Filiale filiale) {
        Set<Metrique> visibles = EnumSet.noneOf(Metrique.class);
        Arrays.stream(Metrique.values()).filter(m -> m.filiales().contains(filiale)).forEach(visibles::add);
        return new PerimetreAlertes(Set.copyOf(visibles));
    }

    public boolean estComplet() {
        return metriques == null;
    }

    public boolean estVide() {
        return metriques != null && metriques.isEmpty();
    }

    public boolean inclut(Metrique metrique) {
        return metriques == null || metriques.contains(metrique);
    }
}
