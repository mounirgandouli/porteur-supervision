package tn.tukhnanutha.interventions.domaine;

import java.util.Set;

/** Domaines vérifiables lors d'un contrôle préventif. */
public enum DomaineControle {
    ENERGIE(Set.of("BATTERIE_PCT")),
    RESEAU(Set.of("DEBIT_MBPS", "HORS_LIGNE")),
    ECRAN(Set.of("ECRAN_ACTIF")),
    METEO(Set.of("TEMPERATURE_C"));

    private final Set<String> metriques;

    DomaineControle(Set<String> metriques) {
        this.metriques = metriques;
    }

    public boolean visiblePour(Set<String> metriquesFiliale) {
        return metriques.stream().anyMatch(metriquesFiliale::contains);
    }

    public Set<String> metriques() {
        return metriques;
    }
}
