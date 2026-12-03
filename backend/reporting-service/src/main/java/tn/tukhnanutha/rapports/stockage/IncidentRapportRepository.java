package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface IncidentRapportRepository extends JpaRepository<IncidentRapport, Long> {

    List<IncidentRapport> findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(Collection<String> codes,
                                                                                       Instant debut, Instant fin);
}
