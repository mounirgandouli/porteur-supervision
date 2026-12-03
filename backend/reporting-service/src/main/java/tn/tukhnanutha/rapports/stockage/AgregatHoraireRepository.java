package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AgregatHoraireRepository extends JpaRepository<AgregatHoraire, Long> {

    Optional<AgregatHoraire> findByPorteurCodeAndHeure(String porteurCode, Instant heure);

    List<AgregatHoraire> findByPorteurCodeInAndHeureGreaterThanEqualAndHeureLessThan(Collection<String> codes,
                                                                                    Instant debut, Instant fin);

    /** Première heure de télémétrie de chaque Porteur : [code, heure]. */
    @Query("select a.porteurCode, min(a.heure) from AgregatHoraire a where a.porteurCode in :codes group by a.porteurCode")
    List<Object[]> premieresHeures(@Param("codes") Collection<String> codes);
}
