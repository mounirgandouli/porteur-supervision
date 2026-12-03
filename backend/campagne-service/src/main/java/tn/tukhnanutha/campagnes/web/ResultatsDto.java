package tn.tukhnanutha.campagnes.web;

import tn.tukhnanutha.campagnes.service.ResultatsService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Résultats d'une campagne (heures simulées ; le temps réel correspondant dépend de l'accélération du simulateur). */
public record ResultatsDto(
        Long campagneId, String titre, String annonceurNom, String statut, String statutLibelle, LocalDate dateDebut,
        LocalDate dateFin, double heuresPrevues, double heuresDiffusees, double tauxDiffusionPct,
        double audienceEstimee, double utilisateurHeures, List<ParEcranDto> ecrans, List<ParVilleDto> villes,
        List<InterruptionDto> interruptions, Map<String, Long> commandes, String noteHeures) {

    public record ParEcranDto(String code, String ville, String type, double heuresPrevues, double heuresDiffusees,
                              double tauxDiffusionPct, double audienceMoyenne, long interruptions,
                              Map<String, Double> heuresPerduesParCause) {
    }

    public record ParVilleDto(String ville, int ecrans, double heuresPrevues, double heuresDiffusees,
                              double tauxDiffusionPct, double audienceEstimee) {
    }

    public record InterruptionDto(String porteurCode, String ville, String cause, String causeLibelle, Instant debut,
                                  Instant fin, Double dureeSimuleeMin, Long dureeReelleS) {
    }

    private static double heures(double secondes) {
        return Math.round(secondes / 36.0) / 100.0;
    }

    private static double pct(double taux) {
        return Math.round(taux * 1000.0) / 10.0;
    }

    public static ResultatsDto de(ResultatsService.Resultats r) {
        var c = r.vue().campagne();
        return new ResultatsDto(c.id(), c.titre(), r.vue().annonceurNom(), c.statut().name(), c.statut().libelle(),
                c.periode().debut(), c.periode().fin(), heures(r.prevuS()), heures(r.diffuseS()), pct(r.taux()),
                Math.round(r.audience() * 10.0) / 10.0, Math.round(r.utilisateurHeures() * 10.0) / 10.0,
                r.ecrans().stream().map(e -> new ParEcranDto(e.code(), e.ville(), e.type(), heures(e.prevuS()),
                        heures(e.diffuseS()), pct(e.taux()), Math.round(e.audienceMoyenne() * 10.0) / 10.0,
                        e.interruptions(), e.perduParCause().entrySet().stream().collect(
                        java.util.stream.Collectors.toMap(x -> x.getKey().name(), x -> heures(x.getValue()))))).toList(),
                r.villes().stream().map(v -> new ParVilleDto(v.ville(), v.ecrans(), heures(v.prevuS()),
                        heures(v.diffuseS()), pct(v.taux()), Math.round(v.audience() * 10.0) / 10.0)).toList(),
                r.interruptions().stream().map(i -> new InterruptionDto(i.code(), i.ville(), i.cause().name(),
                        i.cause().libelle(), i.debut(), i.fin(),
                        i.dureeSimS() == null ? null : Math.round(i.dureeSimS() / 6.0) / 10.0, i.dureeReelleS())).toList(),
                r.commandes(),
                "Les heures sont des heures de diffusion (simulées avec le simulateur) ; les dates sont des jours réels.");
    }
}
