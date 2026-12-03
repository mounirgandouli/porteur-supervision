package tn.tukhnanutha.commandes.domaine;

/**
 * État courant d'un Porteur, tel que le voit la supervision (sous-ensemble du PorteurDto du service Télémétrie).
 *
 * @param type       A, B, C ou D (le type D n'a pas d'écran)
 * @param statut     EN_SERVICE, DEGRADE ou HORS_LIGNE
 * @param statutParc PLANIFIE, EN_SERVICE, EN_MAINTENANCE ou RETIRE
 */
public record EtatPorteur(String code, String type, String statut, String statutParc) {

    public boolean avecEcran() {
        return !"D".equals(type);
    }
}
