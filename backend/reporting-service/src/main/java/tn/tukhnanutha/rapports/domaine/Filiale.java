package tn.tukhnanutha.rapports.domaine;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Filiales du groupe, avec les métriques d'alerte qui les concernent (même correspondance que le service Alertes),
 * les sections du tableau de bord qu'un responsable de la filiale voit (BF10) et son espace dédié.
 */
public enum Filiale {
    /** Publicité : alertes écran, disponibilité des écrans, audience (exposition publicitaire). */
    TPUB(Set.of("ECRAN_ACTIF"), EnumSet.of(Section.ALERTES, Section.DISPONIBILITE_ECRANS, Section.AUDIENCE), Espace.ECRANS),
    /** Connectivité : alertes réseau, disponibilité réseau, audience Wi-Fi. */
    AEROLINK(Set.of("DEBIT_MBPS", "HORS_LIGNE"),
            EnumSet.of(Section.ALERTES, Section.DISPONIBILITE_RESEAU, Section.AUDIENCE), Espace.RESEAU),
    /** Météo : capteurs, alertes de température. */
    ANEO(Set.of("TEMPERATURE_C"), EnumSet.of(Section.ALERTES), Espace.METEO),
    /** Énergie solaire : alertes batterie et indicateurs d'énergie. */
    SPH_AIR(Set.of("BATTERIE_PCT"), EnumSet.of(Section.ALERTES, Section.ENERGIE), Espace.ENERGIE),
    /** Énergie éolienne et stockage. */
    AXGEN(Set.of("BATTERIE_PCT"), EnumSet.of(Section.ALERTES, Section.ENERGIE), Espace.ENERGIE),
    /** Exploitation (les opérateurs) : toutes les alertes, commandes et interventions. */
    TPOT(null, EnumSet.of(Section.ALERTES, Section.COMMANDES), Espace.OPERATIONS),
    /** Données : complétude de la télémétrie, aucune alerte. */
    TDC(Set.of(), EnumSet.noneOf(Section.class), Espace.DONNEES);

    private final Set<String> metriques;
    private final Set<Section> sections;
    private final Espace espace;

    Filiale(Set<String> metriques, Set<Section> sections, Espace espace) {
        this.metriques = metriques;
        this.sections = sections;
        this.espace = espace;
    }

    /** Métriques d'alerte de la filiale ; null pour TPOT, qui les voit toutes. */
    public Set<String> metriques() {
        return metriques;
    }

    public boolean voitTout() {
        return metriques == null;
    }

    public Espace espace() {
        return espace;
    }

    /** Sections vues par un responsable ; les interventions liées à ses alertes s'ajoutent s'il a des alertes. */
    public Set<Section> sections() {
        Set<Section> s = sections.isEmpty() ? EnumSet.noneOf(Section.class) : EnumSet.copyOf(sections);
        if (voitTout() || !metriques.isEmpty()) {
            s.add(Section.INTERVENTIONS);
            s.add(Section.INCIDENTS);
        }
        return s;
    }

    /** Set.of(...).contains(null) lève une exception : une métrique absente ne concerne aucune filiale. */
    public boolean concerne(String metrique) {
        return metrique != null && (voitTout() || metriques.contains(metrique));
    }

    public static Optional<Filiale> depuis(String valeur) {
        return Arrays.stream(values()).filter(f -> f.name().equalsIgnoreCase(valeur)).findFirst();
    }
}
