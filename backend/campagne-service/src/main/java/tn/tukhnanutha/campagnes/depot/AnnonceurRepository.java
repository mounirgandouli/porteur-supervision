package tn.tukhnanutha.campagnes.depot;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AnnonceurRepository extends JpaRepository<AnnonceurEntite, Long> {
    boolean existsByNomIgnoreCase(String nom);

    java.util.Optional<AnnonceurEntite> findByNomIgnoreCase(String nom);
}
