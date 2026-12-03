package tn.tukhnanutha.alertes.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.alertes.domaine.RegleAlerte;

import java.util.List;

public interface RegleAlerteRepository extends JpaRepository<RegleAlerte, Long> {

    List<RegleAlerte> findAllByOrderByIdAsc();

    List<RegleAlerte> findByActiveTrue();
}
