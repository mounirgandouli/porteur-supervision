package tn.tukhnanutha.alertes.kafka;

/**
 * Message du topic « predictions » publié par le service IA (BF8) ; seuls ces champs sont lus.
 *
 * @param autonomieH     heures avant de passer sous 20 % de batterie (prévision)
 * @param risque         risque de panne dans l'heure, de 0 à 100
 * @param metriqueAlerte métrique en cause pour le routage par filiale (BATTERIE_PCT, ECRAN_ACTIF, DEBIT_MBPS…)
 * @param explication    phrase en français qui justifie la prédiction
 */
public record PredictionRecue(String porteurCode, Double autonomieH, Integer risque, String metriqueAlerte,
                              String explication, java.time.Instant horodatage, java.time.Instant mesureLe,
                              java.time.Instant calculeeLe, java.time.Instant expireLe, String fraicheur) {

    /** Écart d'horloge toléré entre ia-service et ce service (une mesure « du futur » d'au plus cet écart reste valable). */
    public static final long TOLERANCE_HORLOGE_SECONDES = 5;

    public boolean estActuelle(java.time.Instant maintenant, long validiteSecondes) {
        var mesure = mesureLe != null ? mesureLe : horodatage;
        var avecTolerance = maintenant.plusSeconds(TOLERANCE_HORLOGE_SECONDES);
        return mesure != null && !mesure.isAfter(avecTolerance)
                && !mesure.isBefore(maintenant.minusSeconds(validiteSecondes))
                && (expireLe == null || !expireLe.isBefore(maintenant))
                && !"PERIMEE".equals(fraicheur)
                && (calculeeLe == null || (!calculeeLe.isAfter(avecTolerance) && !calculeeLe.isBefore(mesure)));
    }

    public int risqueOuZero() {
        return risque == null ? 0 : risque;
    }
}
