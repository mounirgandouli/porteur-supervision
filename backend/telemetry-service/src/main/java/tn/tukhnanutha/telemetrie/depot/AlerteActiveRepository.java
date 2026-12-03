package tn.tukhnanutha.telemetrie.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.telemetrie.domaine.AlerteActive;

import java.util.Collection;
import java.util.List;

public interface AlerteActiveRepository extends JpaRepository<AlerteActive, Long> {

    List<AlerteActive> findByPorteurCode(String porteurCode);

    List<AlerteActive> findByPorteurCodeIn(Collection<String> porteurCodes);

    void deleteByPorteurCode(String porteurCode);
}
