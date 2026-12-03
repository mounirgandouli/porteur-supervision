package tn.tukhnanutha.rapports.stockage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface RapportHebdoRepository extends JpaRepository<RapportHebdo, Long> {

    boolean existsByFilialeAndDebut(String filiale, LocalDate debut);

    /** Historique d'une filiale, les plus récents d'abord (les contenus PDF et Excel ne sont pas chargés). */
    @Query("select new tn.tukhnanutha.rapports.stockage.ResumeRapportHebdo(r.id, r.filiale, r.debut, r.fin, r.genereLe)"
            + " from RapportHebdo r where r.filiale = :filiale order by r.debut desc")
    List<ResumeRapportHebdo> historique(@Param("filiale") String filiale);
}
