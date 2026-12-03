package tn.tukhnanutha.interventions.depot;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.interventions.domaine.MouvementStock;

import java.util.List;

public interface MouvementStockRepository extends JpaRepository<MouvementStock, Long> {
    List<MouvementStock> findAllByOrderByDateDescIdDesc(Pageable pageable);
}
