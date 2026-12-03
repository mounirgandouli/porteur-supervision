package tn.tukhnanutha.telemetrie.dto;

import tn.tukhnanutha.telemetrie.domaine.Porteur;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.StatutPorteur;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;

import java.time.Instant;
import java.util.List;

public record PorteurDto(
        String code,
        TypePorteur type,
        String ville,
        double latitude,
        double longitude,
        StatutPorteur statut,
        StatutParc statutParc,
        List<String> raisons,
        Instant derniereMesureAt,
        String heureSimulee,
        double batteriePct,
        double productionW,
        double consommationW,
        int utilisateursWifi,
        double debitMbps,
        boolean ecranActif,
        double temperatureC,
        boolean modeEconomie,
        String contenuEcran,
        List<String> pannesSimulees
) {
    public PorteurDto sansPannesSimulees() {
        return pannesSimulees == null || pannesSimulees.isEmpty() ? this : new PorteurDto(code, type, ville, latitude,
                longitude, statut, statutParc, raisons, derniereMesureAt, heureSimulee, batteriePct, productionW,
                consommationW, utilisateursWifi, debitMbps, ecranActif, temperatureC, modeEconomie, contenuEcran,
                List.of());
    }

    public static PorteurDto depuis(Porteur p) {
        return depuis(p, p.listeRaisons());
    }

    /** @param raisons raisons visibles par l'utilisateur (filtrées pour un responsable de filiale) */
    public static PorteurDto depuis(Porteur p, List<String> raisons) {
        return new PorteurDto(p.getCode(), p.getType(), p.getVille(), p.getLatitude(), p.getLongitude(),
                p.getStatut(), p.getStatutParc(), raisons, p.getDerniereMesureAt(), p.getHeureSimulee(), p.getBatteriePct(),
                p.getProductionW(), p.getConsommationW(), p.getUtilisateursWifi(), p.getDebitMbps(),
                p.isEcranActif(), p.getTemperatureC(), p.isModeEconomie(), p.getContenuEcran(), p.getPannesSimulees());
    }
}
