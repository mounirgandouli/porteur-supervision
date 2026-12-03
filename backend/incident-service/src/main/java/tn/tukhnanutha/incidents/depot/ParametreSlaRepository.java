package tn.tukhnanutha.incidents.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.incidents.domaine.ParametreSla;
import tn.tukhnanutha.incidents.domaine.Priorite;

public interface ParametreSlaRepository extends JpaRepository<ParametreSla, Priorite> {
}
