package tn.tukhnanutha.campagnes.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InterruptionRepository extends JpaRepository<InterruptionEntite, Long> {

    List<InterruptionEntite> findByCampagneIdOrderByDebutAsc(Long campagneId);

    List<InterruptionEntite> findByFinIsNull();
}
