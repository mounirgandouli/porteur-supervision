package tn.tukhnanutha.rapports;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * @param fuseau             fuseau des jours, de « aujourd'hui » et des rapports hebdomadaires (Africa/Tunis)
 * @param intervalleAttendu  période d'envoi attendue d'un Porteur (taux de réception des données, espace TDC)
 * @param capacitesBatterieWh capacité de batterie par type de Porteur (autonomie, espace énergie)
 */
@ConfigurationProperties(prefix = "rapports")
public record RapportsProperties(ZoneId fuseau, Kafka kafka, List<String> originesAutorisees, Duration intervalleAttendu,
                                 Seuils seuils, Objectifs objectifs, Map<String, Double> capacitesBatterieWh) {

    public record Kafka(boolean enabled) {
    }

    /** Seuils d'état (mêmes valeurs que les règles d'alerte par défaut). */
    public record Seuils(double batterieFaiblePct, double debitFaibleMbps) {
    }

    /** Objectifs affichés à côté des chiffres clés des espaces filiales (réglables). */
    public record Objectifs(double disponibiliteEcransPct, double porteursConnectesPct, double debitMoyenMbps,
                            double batterieMoyennePct, double bilanKwh, double capteursActifsPct,
                            double donneesRecuesPct, double acquittementMin, double reussiteCommandesPct) {
    }
}
