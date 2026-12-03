package tn.tukhnanutha.interventions.depot;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.interventions.domaine.Intervention;
import tn.tukhnanutha.interventions.domaine.NatureIntervention;
import tn.tukhnanutha.interventions.domaine.StatutIntervention;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface InterventionRepository extends JpaRepository<Intervention, Long> {

    List<Intervention> findAllByOrderByCreeLeDescIdDesc(Pageable page);

    /** Toutes les interventions d'un jour, sans la fenêtre des plus récentes (planification des tournées). */
    List<Intervention> findByDatePrevueOrderByCreeLeDescIdDesc(LocalDate datePrevue);

    List<Intervention> findByPorteurCodeAndStatutInAndCreeLeBefore(String porteurCode,
                                                                   Collection<StatutIntervention> statuts, Instant limite);

    /** Suivi des équipements : les contrôles terminés d'un Porteur, sans plafond ni lecture des autres interventions. */
    List<Intervention> findByPorteurCodeAndNatureAndStatut(String porteurCode, NatureIntervention nature,
                                                           StatutIntervention statut);

    List<Intervention> findByNatureAndStatut(NatureIntervention nature, StatutIntervention statut);

    List<Intervention> findByPorteurCodeAndRemplacementPlanifieAndStatutIn(String porteurCode, Boolean remplacementPlanifie,
                                                                           Collection<StatutIntervention> statuts);

    List<Intervention> findByRemplacementPlanifieAndStatutIn(Boolean remplacementPlanifie,
                                                             Collection<StatutIntervention> statuts);
}
