package tn.tukhnanutha.telemetrie.domaine;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Règles qui déterminent l'état technique d'un Porteur. Sans dépendance à Spring : testable unitairement.
 * <p>
 * Plus aucun seuil ici : ce sont les règles d'alerte (configurables dans le service Alertes) qui décident.
 * Un Porteur est DEGRADE s'il a au moins une alerte active MAJEURE ou CRITIQUE, hors « hors ligne »
 * (ce statut-là vient du silence du Porteur, voir {@link #estHorsLigne}) et hors maintenance.
 */
public class EvaluateurStatut {

    public record Evaluation(StatutPorteur statut, List<String> raisons) {
    }

    /** Les plus graves d'abord, puis les plus anciennes. */
    private static final Comparator<AlerteActive> ORDRE_RAISONS = Comparator
            .comparing(AlerteActive::getSeverite, Comparator.reverseOrder())
            .thenComparing(AlerteActive::getOuverteAt, Comparator.nullsLast(Comparator.naturalOrder()));

    /**
     * @param alertesActives alertes OUVERTE ou ACQUITTEE du Porteur
     * @param enMaintenance  un Porteur en maintenance n'est jamais DEGRADE : ses défauts sont attendus
     * @return EN_SERVICE ou DEGRADE, avec pour raisons les messages des alertes (mineures comprises)
     */
    public Evaluation evaluer(List<AlerteActive> alertesActives, boolean enMaintenance) {
        List<AlerteActive> pertinentes = alertesActives.stream()
                .filter(a -> !a.estHorsLigne())
                .sorted(ORDRE_RAISONS)
                .toList();
        boolean degrade = !enMaintenance && pertinentes.stream().anyMatch(a -> a.getSeverite().degrade());
        return new Evaluation(degrade ? StatutPorteur.DEGRADE : StatutPorteur.EN_SERVICE, raisons(pertinentes));
    }

    /** Messages des alertes, hors « hors ligne », des plus graves aux plus anciennes. */
    public static List<String> raisons(List<AlerteActive> alertesActives) {
        return alertesActives.stream()
                .filter(a -> !a.estHorsLigne())
                .sorted(ORDRE_RAISONS)
                .map(AlerteActive::getMessage)
                .toList();
    }

    /** Un Porteur est hors ligne s'il n'a rien envoyé depuis plus que le délai toléré. */
    public boolean estHorsLigne(Instant derniereMesure, Instant maintenant, Duration delaiTolere) {
        return derniereMesure == null || derniereMesure.plus(delaiTolere).isBefore(maintenant);
    }
}
