package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AnomalieRapportRepository extends JpaRepository<AnomalieRapport, Long> {

    Optional<AnomalieRapport> findFirstByPorteurCodeOrderByDebutDesc(String porteurCode);

    /** Anomalies qui recouvrent la période [debut, fin[. */
    List<AnomalieRapport> findByDebutLessThanAndFinGreaterThanEqual(Instant fin, Instant debut);
}
