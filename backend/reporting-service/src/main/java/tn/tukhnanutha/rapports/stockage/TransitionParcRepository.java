package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface TransitionParcRepository extends JpaRepository<TransitionParc, Long> {

    boolean existsByPorteurCodeAndHorodatageAndStatutParc(String porteurCode, Instant horodatage, String statutParc);

    List<TransitionParc> findByPorteurCodeInOrderByHorodatageAsc(Collection<String> codes);
}
