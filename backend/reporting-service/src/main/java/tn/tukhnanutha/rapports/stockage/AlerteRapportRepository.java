package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface AlerteRapportRepository extends JpaRepository<AlerteRapport, Long> {

    List<AlerteRapport> findByPorteurCodeInAndOuverteAtGreaterThanEqualAndOuverteAtLessThan(Collection<String> codes,
                                                                                          Instant debut, Instant fin);

    /** Alertes encore actives (OUVERTE, ACQUITTEE), quelle que soit leur date d'ouverture. */
    List<AlerteRapport> findByStatutIn(Collection<String> statuts);
}
