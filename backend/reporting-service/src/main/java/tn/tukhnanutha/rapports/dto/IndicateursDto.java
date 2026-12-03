package tn.tukhnanutha.rapports.dto;

import tn.tukhnanutha.rapports.domaine.CalculAlertes;
import tn.tukhnanutha.rapports.domaine.CalculAudience;
import tn.tukhnanutha.rapports.domaine.CalculCommandes;
import tn.tukhnanutha.rapports.domaine.CalculEnergie;
import tn.tukhnanutha.rapports.domaine.CalculIncidents;
import tn.tukhnanutha.rapports.domaine.CalculInterventions;
import tn.tukhnanutha.rapports.domaine.CalculPredictions;
import tn.tukhnanutha.rapports.domaine.Periode;
import tn.tukhnanutha.rapports.domaine.Section;

import java.time.Instant;
import java.util.List;

/**
 * Indicateurs du tableau de bord pour une période et des filtres. Une section hors du périmètre de l'utilisateur
 * est absente (null) : un responsable de filiale ne reçoit que les siennes.
 *
 * @param villes,types valeurs proposées dans les filtres
 * @param filiale      filiale d'un responsable, null pour ADMIN et DIRECTION
 */
public record IndicateursDto(
        PeriodeDto periode,
        String ville,
        String type,
        List<String> villes,
        List<String> types,
        String filiale,
        List<Section> sections,
        int nombrePorteurs,
        Instant genereLe,
        DisponibiliteDto disponibilite,
        CalculEnergie.Resultat energie,
        CalculAlertes.Resultat alertes,
        CalculCommandes.Resultat commandes,
        CalculInterventions.Resultat interventions,
        CalculAudience.Resultat audience,
        /** IA prédictive (BF8) : pannes anticipées, temps gagné, Porteurs les plus à risque. */
        CalculPredictions.Resultat predictions,
        /** Incidents et SLA (BF11) : taux respectés par priorité, filiale et technicien, délais moyens, escalades. */
        CalculIncidents.Resultat incidents
) {
    public record PeriodeDto(Periode code, String libelle, Instant debut, Instant fin) {
    }

    /**
     * Disponibilités (%). Chaque taux est null s'il est hors du périmètre ou sans donnée.
     *
     * @param tauxEnService % du temps EN_SERVICE (hors maintenance)
     * @param tauxDegrade   % du temps DEGRADE
     * @param tauxReseau    % du temps sans être HORS_LIGNE
     * @param tauxEcrans    % des mesures avec l'écran allumé (types A, B, C)
     */
    public record DisponibiliteDto(Double tauxEnService, Double tauxDegrade, Double tauxReseau, Double tauxEcrans,
                                   List<Ligne> parVille, List<Ligne> evolution, List<LignePorteur> parPorteur) {
    }

    /** Une ville ou une tranche de temps. */
    public record Ligne(String libelle, Double enService, Double reseau, Double ecrans) {
    }

    public record LignePorteur(String code, String ville, String type, Double enService, Double degrade,
                               Double reseau, Double ecrans) {
    }
}
