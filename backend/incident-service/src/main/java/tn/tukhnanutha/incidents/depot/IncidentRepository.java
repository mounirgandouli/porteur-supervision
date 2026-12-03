package tn.tukhnanutha.incidents.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.tukhnanutha.incidents.domaine.Incident;
import tn.tukhnanutha.incidents.domaine.StatutIncident;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    /** Dernier incident d'un Porteur (le plus récent). */
    Optional<Incident> findFirstByPorteurCodeOrderByIdDesc(String porteurCode);

    @Query("select i from Incident i join i.alertes a where a.alerteId = :alerteId")
    Optional<Incident> trouverParAlerte(@Param("alerteId") Long alerteId);

    long countByStatutInAndPriorite(Collection<StatutIncident> statuts, tn.tukhnanutha.incidents.domaine.Priorite priorite);

    List<Incident> findByStatut(StatutIncident statut);

    List<Incident> findByStatutIn(Collection<StatutIncident> statuts);

    /** Les 500 incidents les plus récents (v0.1 : le filtrage par périmètre se fait en mémoire). */
    List<Incident> findTop500ByOrderByIdDesc();
}
