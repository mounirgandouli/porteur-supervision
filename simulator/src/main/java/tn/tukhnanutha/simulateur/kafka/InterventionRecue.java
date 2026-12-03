package tn.tukhnanutha.simulateur.kafka;

import java.util.List;
import java.util.Map;

/**
 * Message du topic « interventions » publié par le service Interventions (InterventionDto là-bas) ;
 * seuls ces champs sont lus.
 *
 * @param statut PLANIFIEE, EN_COURS, TERMINEE ou ANNULEE
 * @param domainesControle domaines contrôlés d'une intervention préventive (ENERGIE, RESEAU, ECRAN, METEO)
 * @param piecesRemplacees pièces posées, par domaine (la clé ENERGIE = batterie remplacée)
 */
public record InterventionRecue(Long id, String porteurCode, String statut, String nature,
                                List<String> domainesControle, Map<String, Object> piecesRemplacees) {

    public InterventionRecue(Long id, String porteurCode, String statut, String nature) {
        this(id, porteurCode, statut, nature, null, null);
    }

    public boolean estTerminee() {
        return "TERMINEE".equals(statut);
    }

    /** Les anciens messages sans nature restent des interventions correctives. */
    public boolean estCorrectiveTerminee() {
        return estTerminee() && (nature == null || "CORRECTIVE".equals(nature));
    }

    /** Terminée, non corrective, et qui porte sur l'énergie (domaine contrôlé ou batterie remplacée). */
    public boolean estEnergieTerminee() {
        return estTerminee() && !estCorrectiveTerminee()
                && ((domainesControle != null && domainesControle.contains("ENERGIE"))
                || (piecesRemplacees != null && piecesRemplacees.containsKey("ENERGIE")));
    }
}
