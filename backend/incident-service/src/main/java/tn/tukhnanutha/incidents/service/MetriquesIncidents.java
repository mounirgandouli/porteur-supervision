package tn.tukhnanutha.incidents.service;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.domaine.Priorite;
import tn.tukhnanutha.incidents.domaine.StatutIncident;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/** Métrique métier Prometheus : incidents ouverts (actifs, non résolus) par priorité. */
@Component
public class MetriquesIncidents {

    public MetriquesIncidents(MeterRegistry registre, IncidentRepository incidents) {
        List<StatutIncident> actifs = Arrays.stream(StatutIncident.values()).filter(StatutIncident::estActif).toList();
        for (Priorite priorite : Priorite.values()) {
            Supplier<Number> valeur = AvecCache.pendant(5_000, () -> incidents.countByStatutInAndPriorite(actifs, priorite));
            Gauge.builder("supervision.incidents.ouverts", valeur)
                    .description("Incidents ouverts (OUVERT, ACQUITTE, EN_INTERVENTION) par priorité")
                    .tag("priorite", priorite.name())
                    .register(registre);
        }
    }
}
