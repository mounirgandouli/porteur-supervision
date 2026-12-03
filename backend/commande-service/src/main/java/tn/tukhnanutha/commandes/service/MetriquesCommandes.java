package tn.tukhnanutha.commandes.service;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.commandes.depot.CommandeRepository;
import tn.tukhnanutha.commandes.domaine.StatutCommande;

import java.util.function.Supplier;

/** Métrique métier Prometheus : nombre de commandes par statut (lu en base, mis en cache quelques secondes). */
@Component
public class MetriquesCommandes {

    public MetriquesCommandes(MeterRegistry registre, CommandeRepository commandes) {
        for (StatutCommande statut : StatutCommande.values()) {
            Supplier<Number> valeur = AvecCache.pendant(5_000, () -> commandes.countByStatut(statut));
            Gauge.builder("supervision.commandes", valeur)
                    .description("Commandes à distance par statut")
                    .tag("statut", statut.name())
                    .register(registre);
        }
    }
}
