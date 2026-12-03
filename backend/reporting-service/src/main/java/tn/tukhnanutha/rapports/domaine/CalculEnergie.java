package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.Horaire;
import tn.tukhnanutha.rapports.domaine.Periode.Tranche;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Énergie produite (solaire, éolien) et consommée, en kWh, à partir des agrégats horaires. */
public final class CalculEnergie {

    private CalculEnergie() {
    }

    public record PointEnergie(String libelle, Double solaireKwh, Double eolienKwh, Double consommationKwh) {
    }

    public record EnergieVille(String ville, Double productionKwh, Double consommationKwh, Double bilanKwh) {
    }

    public record Resultat(Double solaireKwh, Double eolienKwh, Double productionKwh, Double consommationKwh,
                           Double bilanKwh, List<PointEnergie> evolution, List<EnergieVille> parVille) {
    }

    /** @param villes ville de chaque Porteur (code → ville) */
    public static Resultat calculer(List<Horaire> horaires, List<Tranche> tranches, Map<String, String> villes) {
        double solaire = 0, eolien = 0, conso = 0;
        for (Horaire h : horaires) {
            solaire += h.solaireWh();
            eolien += h.eolienWh();
            conso += h.consommationWh();
        }
        List<PointEnergie> evolution = tranches.stream().map(t -> {
            double s = 0, e = 0, c = 0;
            for (Horaire h : horaires) {
                if (!h.heure().isBefore(t.debut()) && h.heure().isBefore(t.fin())) {
                    s += h.solaireWh();
                    e += h.eolienWh();
                    c += h.consommationWh();
                }
            }
            return new PointEnergie(t.libelle(), kwh(s), kwh(e), kwh(c));
        }).toList();

        Map<String, double[]> parVille = new TreeMap<>();
        for (Horaire h : horaires) {
            double[] v = parVille.computeIfAbsent(villes.getOrDefault(h.code(), "?"), k -> new double[2]);
            v[0] += h.solaireWh() + h.eolienWh();
            v[1] += h.consommationWh();
        }
        List<EnergieVille> villesResultat = parVille.entrySet().stream()
                .map(e -> new EnergieVille(e.getKey(), kwh(e.getValue()[0]), kwh(e.getValue()[1]),
                        kwh(e.getValue()[0] - e.getValue()[1])))
                .toList();
        return new Resultat(kwh(solaire), kwh(eolien), kwh(solaire + eolien), kwh(conso), kwh(solaire + eolien - conso),
                evolution, villesResultat);
    }

    private static Double kwh(double wh) {
        return Point.arrondir(wh / 1000.0);
    }
}
