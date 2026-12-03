package tn.tukhnanutha.telemetrie.dto;

import tn.tukhnanutha.telemetrie.domaine.Mesure;

import java.time.Instant;

public record MesureDto(
        Instant horodatage,
        double batteriePct,
        double productionSolaireW,
        double productionEolienneW,
        double consommationW,
        int utilisateursWifi,
        double debitMbps,
        boolean ecranActif,
        double temperatureC,
        double humiditePct,
        double ventKmh
) {
    public static MesureDto depuis(Mesure m) {
        return new MesureDto(m.getHorodatage(), m.getBatteriePct(), m.getProductionSolaireW(),
                m.getProductionEolienneW(), m.getConsommationW(), m.getUtilisateursWifi(), m.getDebitMbps(),
                m.isEcranActif(), m.getTemperatureC(), m.getHumiditePct(), m.getVentKmh());
    }
}
