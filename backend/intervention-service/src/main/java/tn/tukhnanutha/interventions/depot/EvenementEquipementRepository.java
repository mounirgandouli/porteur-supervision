package tn.tukhnanutha.interventions.depot;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.EvenementEquipement;

import java.util.List;
import java.util.Optional;

public interface EvenementEquipementRepository extends JpaRepository<EvenementEquipement, Long> {
    List<EvenementEquipement> findAllByOrderByDateEvenementDescIdDesc(Pageable pageable);
    Optional<EvenementEquipement> findFirstByPorteurCodeAndDomaineOrderByDateEvenementDescIdDesc(String code, DomaineControle domaine);
    Optional<EvenementEquipement> findByInterventionIdAndDomaine(Long interventionId, DomaineControle domaine);
    boolean existsByPorteurCodeAndDomaine(String code, DomaineControle domaine);
    List<EvenementEquipement> findByPorteurCodeOrderByDateEvenementDescIdDesc(String code);
    List<EvenementEquipement> findAllByOrderByDateEvenementDescIdDesc();
}
