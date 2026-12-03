package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface CommandeRapportRepository extends JpaRepository<CommandeRapport, Long> {

    List<CommandeRapport> findByPorteurCodeInAndCreeLeGreaterThanEqualAndCreeLeLessThan(Collection<String> codes,
                                                                                       Instant debut, Instant fin);
}
