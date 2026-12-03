package tn.tukhnanutha.incidents.domaine;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/**
 * Filiales du groupe (attribut « filiale » des comptes RESPONSABLE_FILIALE dans Keycloak), avec les métriques
 * d'alerte qui les concernent : même correspondance que le service Alertes (Metrique.filiales()).
 */
public enum Filiale {
    /** Publicité : les écrans. */
    TPUB("ECRAN_ACTIF"),
    /** Connectivité : débit Wi-Fi et liaison réseau. */
    AEROLINK("DEBIT_MBPS", "HORS_LIGNE"),
    /** Météo : alertes de température. */
    ANEO("TEMPERATURE_C"),
    /** Énergie solaire. */
    SPH_AIR("BATTERIE_PCT"),
    /** Énergie éolienne et stockage. */
    AXGEN("BATTERIE_PCT"),
    /** Exploitation (les opérateurs) : tous les incidents ; reçoit l'escalade de niveau 1. */
    TPOT,
    TDC;

    private final Set<String> metriques;

    Filiale(String... metriques) {
        this.metriques = Set.of(metriques);
    }

    public Set<String> metriques() {
        return metriques;
    }

    /** TPOT, la filiale d'exploitation, voit tous les incidents. */
    public boolean voitTout() {
        return this == TPOT;
    }

    public static Optional<Filiale> depuis(String valeur) {
        return Arrays.stream(values()).filter(f -> f.name().equalsIgnoreCase(valeur)).findFirst();
    }
}
