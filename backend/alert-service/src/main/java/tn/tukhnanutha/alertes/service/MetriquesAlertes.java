package tn.tukhnanutha.alertes.service;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.depot.AlerteRepository;
import tn.tukhnanutha.alertes.domaine.Severite;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;

import java.util.List;
import java.util.function.Supplier;

/**
 * Métrique métier Prometheus : alertes ouvertes (OUVERTE ou ACQUITTEE) par sévérité, lue en base au moment de chaque
 * collecte, avec une courte mise en cache pour ne pas solliciter la base à chaque scrape.
 */
@Component
public class MetriquesAlertes {

    private static final List<StatutAlerte> ACTIVES = List.of(StatutAlerte.OUVERTE, StatutAlerte.ACQUITTEE);

    public MetriquesAlertes(MeterRegistry registre, AlerteRepository alertes) {
        for (Severite severite : Severite.values()) {
            Supplier<Number> valeur = AvecCache.pendant(5_000, () -> alertes.countByStatutInAndSeverite(ACTIVES, severite));
            Gauge.builder("supervision.alertes.ouvertes", valeur)
                    .description("Alertes actives (ouvertes ou acquittées) par sévérité")
                    .tag("severite", severite.name())
                    .register(registre);
        }
    }
}
