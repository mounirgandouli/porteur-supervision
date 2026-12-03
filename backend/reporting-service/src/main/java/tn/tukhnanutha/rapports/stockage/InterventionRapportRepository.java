package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface InterventionRapportRepository extends JpaRepository<InterventionRapport, Long> {

    List<InterventionRapport> findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(Collection<String> codes,
                                                                                           Instant debut, Instant fin);

    /** Interventions ouvertes (PLANIFIEE, EN_COURS), quelle que soit leur date de création. */
    List<InterventionRapport> findByStatutIn(Collection<String> statuts);
}
