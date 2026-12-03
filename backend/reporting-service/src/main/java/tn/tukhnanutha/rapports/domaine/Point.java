package tn.tukhnanutha.rapports.domaine;

/**
 * Une valeur nommée d'un graphique ou d'un tableau (tranche de temps, ville, heure…).
 *
 * @param valeur null quand il n'y a aucune donnée (ex. aucun Porteur en service sur la tranche)
 */
public record Point(String libelle, Double valeur) {

    /** Arrondi à une décimale pour l'affichage et les exports. */
    public static Double arrondir(Double x) {
        return x == null || x.isNaN() || x.isInfinite() ? null : Math.round(x * 10) / 10.0;
    }

    /** Pourcentage a / b, ou null si b est nul. */
    public static Double pourcentage(double a, double b) {
        return b <= 0 ? null : arrondir(100.0 * a / b);
    }
}
