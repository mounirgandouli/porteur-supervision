package tn.tukhnanutha.rapports.kafka;

import java.time.Instant;

/**
 * Messages des topics lus par le service Rapports : seuls les champs utiles aux indicateurs (sous-ensembles des
 * contrats publiés par les autres services, les champs inconnus sont ignorés).
 */
public final class Messages {

    private Messages() {
    }

    /** Topic « mesures » (MesureDiffusee du service Télémétrie). Position et réglages : null dans l'historique ancien. */
    public record MesureRecue(String porteurCode, String type, String ville, Double latitude, Double longitude,
                              Instant horodatage, String heureSimulee, double batteriePct,
                              double productionSolaireW, double productionEolienneW, double consommationW,
                              int utilisateursWifi, double debitMbps, boolean ecranActif, double temperatureC,
                              double humiditePct, double ventKmh, Boolean modeEconomie, String contenuEcran) {
    }

    /** Topic « statuts » (ChangementStatut du service Télémétrie). */
    public record ChangementStatut(String porteurCode, String ancienStatut, String nouveauStatut, Instant horodatage) {
    }

    /** Topic « parc » (EvenementParc du service Parc) ; porteur est null pour SUPPRESSION et PREMIERE_CONNEXION. */
    public record EvenementParc(String type, String porteurCode, Instant horodatage, Fiche porteur) {

        public record Fiche(String code, String type, String ville, Double latitude, Double longitude, String statut) {
        }
    }

    /** Topic « alertes » ({"type": "NOUVELLE" | "MISE_A_JOUR", "alerte": {...}} du service Alertes). */
    public record EvenementAlerte(String type, Alerte alerte) {

        /** @param type REGLE ou PREDICTION (alerte préventive de l'IA, BF8) ; absent des messages d'avant BF8 */
        public record Alerte(Long id, String porteurCode, String metrique, String severite, String statut,
                             Instant ouverteAt, Instant acquitteeAt, Instant resolueAt, String type) {
        }
    }

    /** Topic « predictions » (service IA, BF8) : autonomie prévue (h), risque (0-100), anomalie expliquée. */
    public record PredictionRecue(String porteurCode, String type, String ville, Instant horodatage, Double batteriePct,
                                  Double autonomieH, Integer risque, Boolean anomalie, Double scoreAnomalie,
                                  String metriqueEnCause, String metriqueAlerte, String explication,
                                  String anomalieExplication, Instant mesureLe, Instant calculeeLe, Instant expireLe,
                                  String fraicheur) {
    }

    /**
     * Topic « incidents » (IncidentDto du service Incidents, BF11) : instantané complet après chaque changement.
     * heureServeur = instant de calcul de l'instantané (ordre des messages).
     */
    public record IncidentRecu(Long id, String numero, String porteurCode, String statut, String priorite,
                               Instant creeLe, Instant debutSla, Instant echeanceAcquittement,
                               Instant echeanceResolution, Instant acquitteLe, Instant resoluLe, Instant clotureLe,
                               Integer reouvertures, Boolean acquittementManque, Boolean resolutionManquee,
                               String escaladeMax, java.util.Set<String> metriques, java.util.Set<String> techniciens,
                               Instant heureServeur) {
    }

    /** Topic « commandes » (CommandeDto du service Commandes). */
    public record CommandeRecue(Long id, String porteurCode, String type, String statut, Instant creeLe,
                                Instant dateFin) {
    }

    /** Topic « interventions » (InterventionDto du service Interventions). */
    public record InterventionRecue(Long id, String porteurCode, String alerteMetrique, String technicien,
                                    String technicienNom, String statut, Instant creeLe, Instant dateFin) {
    }
}
