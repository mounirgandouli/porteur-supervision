package tn.tukhnanutha.simulateur.mqtt;


/**
 * Message du topic « simulateur/pannes », ex. {"porteurCode":"TN-SOU-001","panne":"BATTERIE","dureeTicks":20}.
 * AUCUNE répare le Porteur ; ECHEC_COMMANDE fait échouer sa prochaine commande. Une panne BATTERIE forcée ignore
 * la durée : elle dure jusqu'à une intervention terminée (ou AUCUNE).
 *
 * @param dureeTicks nombre d'envois (5 s réelles chacun) ; facultatif, 20 par défaut
 */
public record CommandePanne(String porteurCode, PanneForcee panne, Integer dureeTicks, SeveritePanne severite) {

    public CommandePanne(String porteurCode, PanneForcee panne, Integer dureeTicks) {
        this(porteurCode, panne, dureeTicks, SeveritePanne.CRITIQUE);
    }

    public static final int DUREE_PAR_DEFAUT = 20;
    /** Une heure réelle au plus. */
    public static final int DUREE_MAX = 720;

    public int dureeEffective() {
        if (dureeTicks == null) {
            return DUREE_PAR_DEFAUT;
        }
        return Math.max(1, Math.min(DUREE_MAX, dureeTicks));
    }

    public SeveritePanne severiteEffective() {
        return severite == null ? SeveritePanne.CRITIQUE : severite;
    }
}
