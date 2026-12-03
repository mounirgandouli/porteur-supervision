package tn.tukhnanutha.campagnes.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DiffusionCumulRepository extends JpaRepository<DiffusionCumulEntite, Long> {

    List<DiffusionCumulEntite> findByCampagneId(Long campagneId);

    Optional<DiffusionCumulEntite> findByCampagneIdAndPorteurCode(Long campagneId, String porteurCode);
}
