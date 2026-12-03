package tn.tukhnanutha.telemetrie.depot;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.telemetrie.domaine.Mesure;

import java.util.List;

public interface MesureRepository extends JpaRepository<Mesure, Long> {

    List<Mesure> findByPorteurCodeOrderByHorodatageDesc(String porteurCode, Pageable page);

    void deleteByPorteurCode(String porteurCode);
}
