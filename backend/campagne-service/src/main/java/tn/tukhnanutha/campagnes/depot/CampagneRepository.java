package tn.tukhnanutha.campagnes.depot;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CampagneRepository extends JpaRepository<CampagneEntite, Long> {
    java.util.List<CampagneEntite> findAllByOrderByIdDesc();
}
