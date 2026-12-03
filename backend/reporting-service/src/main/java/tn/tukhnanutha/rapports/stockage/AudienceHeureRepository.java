package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AudienceHeureRepository extends JpaRepository<AudienceHeure, Long> {

    Optional<AudienceHeure> findByPorteurCodeAndJourAndHeureSimulee(String porteurCode, LocalDate jour, int heureSimulee);

    List<AudienceHeure> findByPorteurCodeInAndJourBetween(Collection<String> codes, LocalDate debut, LocalDate fin);
}
