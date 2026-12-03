package tn.tukhnanutha.rapports.domaine;

import java.time.Instant;

/** Données d'entrée des calculs (copies des tables d'agrégats, sans dépendance à JPA). */
public final class Donnees {

    private Donnees() {
    }

    /** Porteur connu du registre des rapports. */
    public record PorteurInfo(String code, String ville, String type) {
    }

    /** Agrégat d'une heure (réelle) pour un Porteur ; énergies en Wh. */
    public record Horaire(String code, Instant heure, double solaireWh, double eolienWh, double consommationWh,
                          long sommeUtilisateurs, long nbMesures, long mesuresAvecEcran, long mesuresEcranActif) {
    }

    /** Utilisateurs Wi-Fi à une heure simulée (0-23) de la journée, pour un Porteur. */
    public record Audience(String code, int heureSimulee, long sommeUtilisateurs, long nbMesures) {
    }

    /**
     * Changement d'état d'un Porteur : statut technique (EN_SERVICE, DEGRADE, HORS_LIGNE) ou statut parc
     * (PLANIFIE, EN_SERVICE, EN_MAINTENANCE, RETIRE).
     *
     * @param ancien état avant le changement, null s'il est inconnu
     */
    public record Transition(String code, Instant instant, String ancien, String nouveau) {
    }

    public record AlerteInfo(long id, String code, String metrique, String severite, Instant ouverteAt,
                             Instant acquitteeAt, Instant resolueAt) {
    }

    /**
     * Incident (BF11) tel que gardé par le service Rapports ; les ensembles ne sont jamais nuls.
     *
     * @param priorite CRITIQUE, HAUTE, MOYENNE ou BASSE
     * @param escaladeMax null, ESCALADE_1 ou ESCALADE_2
     */
    public record IncidentInfo(long id, String numero, String code, String priorite, String statut, Instant creeLe,
                               Instant debutSla, Instant echeanceAcquittement, Instant echeanceResolution,
                               Instant acquitteLe, Instant resoluLe, boolean acquittementManque,
                               boolean resolutionManquee, String escaladeMax, java.util.Set<String> metriques,
                               java.util.Set<String> techniciens) {
    }

    public record CommandeInfo(long id, String code, String type, String statut) {
    }

    public record InterventionInfo(long id, String code, String alerteMetrique, String technicien, String technicienNom,
                                   String statut, Instant creeLe, Instant dateFin) {
    }

    /**
     * Alerte avec son origine (BF8) : type REGLE (ou null, anciennes alertes) ou PREDICTION (alerte préventive de l'IA).
     */
    public record AlerteTypee(long id, String code, String metrique, String severite, String type, Instant ouverteAt,
                              Instant resolueAt) {

        public boolean preventive() {
            return "PREDICTION".equals(type);
        }
    }

    /** Dernière prédiction de l'IA pour un Porteur (topic « predictions »). */
    public record PredictionInfo(String code, String ville, String type, Instant horodatage, Double batteriePct,
                                 Double autonomieH, int risque, boolean anomalie, String metriqueEnCause,
                                 String metriqueAlerte, String explication, String anomalieExplication,
                                 Instant calculeeLe, Instant expireLe) {
        public PredictionInfo(String code, String ville, String type, Instant horodatage, Double batteriePct,
                              Double autonomieH, int risque, boolean anomalie, String metriqueEnCause,
                              String metriqueAlerte, String explication, String anomalieExplication) {
            this(code, ville, type, horodatage, batteriePct, autonomieH, risque, anomalie, metriqueEnCause,
                    metriqueAlerte, explication, anomalieExplication, null,
                    horodatage == null ? null : horodatage.plusSeconds(60));
        }
        public boolean estActuelle(Instant maintenant) {
            Instant avecTolerance = maintenant.plusSeconds(5); // écart d'horloge toléré entre services
            return horodatage != null && !horodatage.isAfter(avecTolerance)
                    && expireLe != null && !expireLe.isBefore(maintenant)
                    && (calculeeLe == null || (!calculeeLe.isAfter(avecTolerance) && !calculeeLe.isBefore(horodatage)));
        }
    }

    /** Anomalie détectée par l'IA : mesures anormales consécutives sur une même métrique. */
    public record AnomalieInfo(String code, Instant debut, Instant fin, String metrique, String metriqueAlerte,
                               String explication, double score) {
    }
}
