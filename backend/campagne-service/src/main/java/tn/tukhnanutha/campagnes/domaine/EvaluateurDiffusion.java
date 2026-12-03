package tn.tukhnanutha.campagnes.domaine;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Règle de preuve de diffusion (sans Spring). Pendant un créneau, un écran diffuse si, simultanément : le Porteur est
 * EN_SERVICE, il n'est pas hors ligne (dernière mesure récente), l'écran est allumé et la télémétrie indique le
 * contenu de la campagne. Une commande exécutée ne prouve rien : seule la mesure compte.
 */
public final class EvaluateurDiffusion {

    private EvaluateurDiffusion() {
    }

    /** Vide = l'écran diffuse ; sinon la cause de l'interruption. */
    public static Optional<CauseInterruption> evaluer(EtatEcran e, String contenuAttendu, Instant maintenant,
                                                      Duration peremptionMesure) {
        if (!"EN_SERVICE".equals(e.statutParc())) {
            return Optional.of(CauseInterruption.MAINTENANCE);
        }
        boolean mesureRecente = e.derniereMesure() != null
                && Duration.between(e.derniereMesure(), maintenant).compareTo(peremptionMesure) <= 0;
        if (e.horsLigne() || !mesureRecente || e.ecranActif() == null) {
            return Optional.of(CauseInterruption.HORS_LIGNE);
        }
        if (!e.ecranActif()) {
            return Optional.of(e.alerteEcranActive() ? CauseInterruption.PANNE : CauseInterruption.ECRAN_ETEINT);
        }
        if (!contenuAttendu.equals(e.contenuEcran())) {
            return Optional.of(CauseInterruption.CONTENU_NON_AFFICHE);
        }
        return Optional.empty();
    }
}
