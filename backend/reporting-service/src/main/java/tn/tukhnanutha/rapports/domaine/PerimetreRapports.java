package tn.tukhnanutha.rapports.domaine;

import java.util.EnumSet;
import java.util.Set;

/**
 * Ce qu'un utilisateur voit du tableau de bord (sans Spring : la règle se teste unitairement).
 *
 * @param filiale   filiale d'un responsable, null pour ADMIN et DIRECTION
 * @param sections  sections visibles
 * @param metriques métriques d'alerte visibles (alertes, interventions liées) ; null = toutes
 */
public record PerimetreRapports(Filiale filiale, Set<Section> sections, Set<String> metriques) {

    public static final PerimetreRapports TOUT = new PerimetreRapports(null, EnumSet.allOf(Section.class), null);
    public static final PerimetreRapports AUCUN = new PerimetreRapports(null, EnumSet.noneOf(Section.class), Set.of());

    public static PerimetreRapports filiale(Filiale f) {
        return new PerimetreRapports(f, f.sections(), f.metriques());
    }

    public boolean voit(Section s) {
        return sections.contains(s);
    }

    public boolean inclutMetrique(String metrique) {
        return metriques == null || (metrique != null && metriques.contains(metrique));
    }
}
