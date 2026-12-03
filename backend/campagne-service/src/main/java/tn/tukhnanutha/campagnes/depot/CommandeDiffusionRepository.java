package tn.tukhnanutha.campagnes.depot;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommandeDiffusionRepository extends JpaRepository<CommandeDiffusionEntite, Long> {

    List<CommandeDiffusionEntite> findTop50ByStatutInOrderByIdAsc(java.util.Collection<String> statuts);

    List<CommandeDiffusionEntite> findByCampagneIdOrderByIdAsc(Long campagneId);
}
