package tn.tukhnanutha.simulateur.modele;

/**
 * Les quatre typologies du Porteur.
 * Les valeurs énergétiques sont des hypothèses de simulation, à ajuster
 * avec les vraies fiches techniques de SPH-AIR / AXGEN.
 */
public enum TypePorteur {

    A("Écran 360°", 180, 3000, 1500, true),
    B("Double écran", 140, 2600, 1200, true),
    C("Écran simple", 90, 2000, 850, true),
    D("Infrastructure", 35, 1200, 300, false);

    private final String libelle;
    private final double consommationEcranW;
    private final double capaciteBatterieWh;
    private final double puissanceSolaireCreteW;
    private final boolean avecEcran;

    TypePorteur(String libelle, double consommationEcranW, double capaciteBatterieWh,
                double puissanceSolaireCreteW, boolean avecEcran) {
        this.libelle = libelle;
        this.consommationEcranW = consommationEcranW;
        this.capaciteBatterieWh = capaciteBatterieWh;
        this.puissanceSolaireCreteW = puissanceSolaireCreteW;
        this.avecEcran = avecEcran;
    }

    public String libelle() { return libelle; }
    public double consommationEcranW() { return consommationEcranW; }
    public double capaciteBatterieWh() { return capaciteBatterieWh; }
    public double puissanceSolaireCreteW() { return puissanceSolaireCreteW; }
    public boolean avecEcran() { return avecEcran; }
}
