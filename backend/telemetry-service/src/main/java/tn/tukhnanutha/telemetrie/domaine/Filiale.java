package tn.tukhnanutha.telemetrie.domaine;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/**
 * Filiales du groupe (attribut « filiale » des comptes RESPONSABLE_FILIALE).
 * Même rattachement des métriques que dans le service Alertes (Metrique.filiales() là-bas).
 */
public enum Filiale {
    /** Publicité : les écrans. */
    TPUB(Set.of("ECRAN_ACTIF")),
    /** Connectivité : débit Wi-Fi et liaison réseau. */
    AEROLINK(Set.of("DEBIT_MBPS", AlerteActive.METRIQUE_HORS_LIGNE)),
    /** Météo : les capteurs (température). */
    ANEO(Set.of("TEMPERATURE_C")),
    /** Énergie solaire. */
    SPH_AIR(Set.of("BATTERIE_PCT")),
    /** Énergie éolienne et stockage. */
    AXGEN(Set.of("BATTERIE_PCT")),
    /** Exploitation (les opérateurs) : toutes les métriques. */
    TPOT(null),
    TDC(Set.of());

    private final Set<String> metriques;

    Filiale(Set<String> metriques) {
        this.metriques = metriques;
    }

    /** Métriques (noms du service Alertes) dont les raisons concernent cette filiale ; vide pour TPOT (tout). */
    public Set<String> metriques() {
        return metriques == null ? Set.of() : metriques;
    }

    /** TPOT, la filiale d'exploitation, voit toutes les raisons. */
    public boolean voitTout() {
        return metriques == null;
    }

    public static Optional<Filiale> depuis(String valeur) {
        return Arrays.stream(values()).filter(f -> f.name().equalsIgnoreCase(valeur)).findFirst();
    }
}
