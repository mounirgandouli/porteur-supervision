package tn.tukhnanutha.telemetrie.dto;

/** Indicateurs consolidés du parc pour les tuiles du tableau de bord. */
public record StatistiquesDto(
        long total,
        long enService,
        long degrades,
        long horsLigne,
        /** Porteurs en maintenance : exclus de enService, degrades et horsLigne (total = somme des quatre). */
        long enMaintenance,
        long utilisateursWifi,
        double batterieMoyennePct,
        double productionTotaleW,
        double consommationTotaleW,
        /** Heure simulée la plus récente (HH:mm), null hors simulation. */
        String heureSimulee
) {
}
