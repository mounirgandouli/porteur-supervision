package tn.tukhnanutha.parc.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.parc.domaine.Deplacement;

import java.util.List;

public interface DeplacementRepository extends JpaRepository<Deplacement, Long> {

    List<Deplacement> findByPorteurCodeOrderByEffectueAtDescIdDesc(String porteurCode);

    void deleteByPorteurCode(String porteurCode);
}
