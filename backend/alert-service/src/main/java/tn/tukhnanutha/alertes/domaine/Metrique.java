package tn.tukhnanutha.alertes.domaine;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Grandeurs sur lesquelles une règle peut porter. Les grandeurs booléennes valent 1 (vrai) ou 0 (faux).
 * Les métriques de source MESURE sont évaluées à chaque mesure, HORS_LIGNE à chaque changement de statut.
 */
public enum Metrique {
    BATTERIE_PCT("Batterie", "%", Source.MESURE, false),
    DEBIT_MBPS("Débit", "Mbps", Source.MESURE, false),
    CONSOMMATION_W("Consommation", "W", Source.MESURE, false),
    TEMPERATURE_C("Température", "°C", Source.MESURE, false),
    UTILISATEURS_WIFI("Utilisateurs Wi-Fi", "", Source.MESURE, false),
    /** 1 = allumé, 0 = éteint. Absente pour un Porteur de type D (sans écran). */
    ECRAN_ACTIF("Écran allumé", "", Source.MESURE, true),
    /** 1 = le Porteur est HORS_LIGNE. */
    HORS_LIGNE("Hors ligne", "", Source.STATUT, true);

    public enum Source { MESURE, STATUT }

    private final String libelle;
    private final String unite;
    private final Source source;
    private final boolean booleenne;

    Metrique(String libelle, String unite, Source source, boolean booleenne) {
        this.libelle = libelle;
        this.unite = unite;
        this.source = source;
        this.booleenne = booleenne;
    }

    public String libelle() { return libelle; }
    public String unite() { return unite; }
    public Source source() { return source; }
    public boolean estBooleenne() { return booleenne; }

    /**
     * Filiales concernées par les alertes de cette métrique (droits des RESPONSABLE_FILIALE) :
     * écran → TPUB, débit et liaison réseau → AEROLINK, batterie → SPH_AIR et AXGEN, température → ANEO (météo).
     * TPOT, la filiale d'exploitation (les opérateurs), voit toutes les alertes.
     */
    public Set<Filiale> filiales() {
        Set<Filiale> f = switch (this) {
            case ECRAN_ACTIF -> EnumSet.of(Filiale.TPUB);
            case DEBIT_MBPS, HORS_LIGNE -> EnumSet.of(Filiale.AEROLINK);
            case BATTERIE_PCT -> EnumSet.of(Filiale.SPH_AIR, Filiale.AXGEN);
            case TEMPERATURE_C -> EnumSet.of(Filiale.ANEO);
            case CONSOMMATION_W, UTILISATEURS_WIFI -> EnumSet.noneOf(Filiale.class);
        };
        f.add(Filiale.TPOT);
        return f;
    }

    /** « 18,5 % », « 3,2 Mbps »… (format français). */
    public String formater(double valeur) {
        String nombre = String.format(Locale.FRANCE, valeur == Math.rint(valeur) ? "%.0f" : "%.1f", valeur);
        return unite.isEmpty() ? nombre : nombre + " " + unite;
    }
}
