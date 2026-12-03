package tn.tukhnanutha.campagnes.service;

import org.springframework.stereotype.Service;
import tn.tukhnanutha.campagnes.depot.CommandeDiffusionEntite;
import tn.tukhnanutha.campagnes.depot.CommandeDiffusionRepository;
import tn.tukhnanutha.campagnes.depot.DiffusionCumulEntite;
import tn.tukhnanutha.campagnes.depot.DiffusionCumulRepository;
import tn.tukhnanutha.campagnes.depot.InterruptionEntite;
import tn.tukhnanutha.campagnes.depot.InterruptionRepository;
import tn.tukhnanutha.campagnes.domaine.CalculAudience;
import tn.tukhnanutha.campagnes.domaine.CauseInterruption;
import tn.tukhnanutha.campagnes.domaine.CumulDiffusion;
import tn.tukhnanutha.campagnes.domaine.EcranParc;
import tn.tukhnanutha.campagnes.parc.RegistreParc;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Résultats d'une campagne : heures diffusées par écran et par ville, taux, audience estimée, interruptions. */
@Service
public class ResultatsService {

    public record ParEcran(String code, String ville, String type, double prevuS, double diffuseS, double taux,
                           double audienceMoyenne, long interruptions, Map<CauseInterruption, Double> perduParCause) {
    }

    public record ParVille(String ville, int ecrans, double prevuS, double diffuseS, double taux, double audience) {
    }

    public record InterruptionVue(String code, String ville, CauseInterruption cause, Instant debut, Instant fin,
                                  Double dureeSimS, Long dureeReelleS) {
    }

    public record Resultats(CampagneService.Vue vue, double prevuS, double diffuseS, double taux, double audience,
                            double utilisateurHeures, List<ParEcran> ecrans, List<ParVille> villes,
                            List<InterruptionVue> interruptions, Map<String, Long> commandes) {
    }

    private final CampagneService campagnes;
    private final DiffusionCumulRepository cumuls;
    private final InterruptionRepository interruptions;
    private final CommandeDiffusionRepository traces;
    private final RegistreParc registre;

    public ResultatsService(CampagneService campagnes, DiffusionCumulRepository cumuls,
                            InterruptionRepository interruptions, CommandeDiffusionRepository traces,
                            RegistreParc registre) {
        this.campagnes = campagnes;
        this.cumuls = cumuls;
        this.interruptions = interruptions;
        this.traces = traces;
        this.registre = registre;
    }

    public Resultats calculer(long campagneId) {
        CampagneService.Vue vue = campagnes.obtenir(campagneId);
        Map<String, CumulDiffusion> parCode = new HashMap<>();
        for (DiffusionCumulEntite e : cumuls.findByCampagneId(campagneId)) {
            parCode.put(e.getPorteurCode(), e.versDomaine());
        }
        List<InterruptionEntite> toutes = interruptions.findByCampagneIdOrderByDebutAsc(campagneId);
        Map<String, Long> nbParEcran = new HashMap<>();
        toutes.forEach(i -> nbParEcran.merge(i.getPorteurCode(), 1L, Long::sum));

        List<ParEcran> ecrans = new ArrayList<>();
        Map<String, List<CumulDiffusion>> parVille = new TreeMap<>();
        Map<String, Integer> nbEcransVille = new HashMap<>();
        for (String code : vue.campagne().ecransFiges()) {
            CumulDiffusion c = parCode.getOrDefault(code, new CumulDiffusion());
            EcranParc p = registre.trouver(code).orElse(null);
            String ville = p == null ? "Inconnue" : p.ville();
            Map<CauseInterruption, Double> perdu = new EnumMap<>(CauseInterruption.class);
            perdu.putAll(c.perduParCause());
            ecrans.add(new ParEcran(code, ville, p == null ? "?" : p.type().name(), c.prevuS(), c.diffuseS(), c.taux(),
                    c.audienceMoyenne(), nbParEcran.getOrDefault(code, 0L), perdu));
            parVille.computeIfAbsent(ville, v -> new ArrayList<>()).add(c);
            nbEcransVille.merge(ville, 1, Integer::sum);
        }
        ecrans.sort(Comparator.comparing(ParEcran::ville).thenComparing(ParEcran::code));

        List<ParVille> villes = new ArrayList<>();
        for (var e : parVille.entrySet()) {
            double prevu = e.getValue().stream().mapToDouble(CumulDiffusion::prevuS).sum();
            double diffuse = e.getValue().stream().mapToDouble(CumulDiffusion::diffuseS).sum();
            villes.add(new ParVille(e.getKey(), nbEcransVille.get(e.getKey()), prevu, diffuse,
                    prevu <= 0 ? 0 : Math.min(1, diffuse / prevu), CalculAudience.calculer(e.getValue()).audienceEstimee()));
        }
        double prevu = ecrans.stream().mapToDouble(ParEcran::prevuS).sum();
        double diffuse = ecrans.stream().mapToDouble(ParEcran::diffuseS).sum();
        var audience = CalculAudience.calculer(parCode.values().stream()
                .filter(c -> vue.campagne().ecransFiges().stream().anyMatch(code -> parCode.get(code) == c)).toList());

        List<InterruptionVue> liste = toutes.stream().map(i -> new InterruptionVue(i.getPorteurCode(),
                registre.trouver(i.getPorteurCode()).map(EcranParc::ville).orElse("Inconnue"), i.getCause(), i.getDebut(),
                i.getFin(), i.getDureeSimS(), i.getDureeReelleS())).toList();

        Map<String, Long> commandes = new TreeMap<>();
        for (CommandeDiffusionEntite t : traces.findByCampagneIdOrderByIdAsc(campagneId)) {
            commandes.merge(t.getStatut(), 1L, Long::sum);
        }
        return new Resultats(vue, prevu, diffuse, prevu <= 0 ? 0 : Math.min(1, diffuse / prevu),
                audience.audienceEstimee(), audience.utilisateurHeures(), ecrans, villes, liste, commandes);
    }
}
