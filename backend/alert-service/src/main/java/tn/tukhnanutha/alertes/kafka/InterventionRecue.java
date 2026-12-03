package tn.tukhnanutha.alertes.kafka;

/**
 * Message du topic « interventions » publié par le service Interventions (InterventionDto là-bas) ;
 * seuls ces champs sont lus.
 *
 * @param alerteId alerte à l'origine de l'intervention, ou null
 * @param statut   PLANIFIEE, EN_COURS, TERMINEE ou ANNULEE
 */
public record InterventionRecue(Long id, String porteurCode, Long alerteId, String statut) {

    public boolean estTermineeSurUneAlerte() {
        return "TERMINEE".equals(statut) && alerteId != null;
    }
}
