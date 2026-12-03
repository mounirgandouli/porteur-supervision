package tn.tukhnanutha.alertes.depot;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.alertes.domaine.Alerte;
import tn.tukhnanutha.alertes.domaine.Metrique;
import tn.tukhnanutha.alertes.domaine.StatutAlerte;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface AlerteRepository extends JpaRepository<Alerte, Long> {

    List<Alerte> findByPorteurCodeAndStatutIn(String porteurCode, Collection<StatutAlerte> statuts);

    /** Alertes actives ouvertes avant un instant donné (pour ne pas résoudre des alertes plus récentes qu'un événement relu). */
    List<Alerte> findByPorteurCodeAndStatutInAndOuverteAtBefore(String porteurCode, Collection<StatutAlerte> statuts,
                                                                 Instant limite);

    /** Alertes préventives actives (type PREDICTION) : surveillance du silence de l'IA. */
    List<Alerte> findByTypeAndStatutIn(tn.tukhnanutha.alertes.domaine.TypeAlerte type, Collection<StatutAlerte> statuts);

    long countByStatutInAndSeverite(Collection<StatutAlerte> statuts, tn.tukhnanutha.alertes.domaine.Severite severite);

    List<Alerte> findByRegleIdAndStatutIn(Long regleId, Collection<StatutAlerte> statuts);

    List<Alerte> findByStatutInOrderByOuverteAtDesc(Collection<StatutAlerte> statuts, Pageable page);

    List<Alerte> findAllByOrderByOuverteAtDesc(Pageable page);

    // Périmètre restreint (responsable de filiale) : filtrage en base pour que la limite reste juste.

    List<Alerte> findByStatutInAndMetriqueInOrderByOuverteAtDesc(Collection<StatutAlerte> statuts,
                                                                 Collection<Metrique> metriques, Pageable page);

    List<Alerte> findByMetriqueInOrderByOuverteAtDesc(Collection<Metrique> metriques, Pageable page);
}
