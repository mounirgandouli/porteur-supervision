package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface TransitionStatutRepository extends JpaRepository<TransitionStatut, Long> {

    boolean existsByPorteurCodeAndHorodatageAndNouveauStatut(String porteurCode, Instant horodatage, String nouveauStatut);

    List<TransitionStatut> findByPorteurCodeInOrderByHorodatageAsc(Collection<String> codes);

    List<TransitionStatut> findByPorteurCodeInAndHorodatageGreaterThanEqualAndHorodatageLessThanOrderByHorodatageAsc(
            Collection<String> codes, Instant debut, Instant fin);
}
