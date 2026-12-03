package tn.tukhnanutha.interventions.depot;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tn.tukhnanutha.interventions.domaine.Piece;

import java.util.List;
import java.util.Optional;

public interface PieceRepository extends JpaRepository<Piece, String> {

    List<Piece> findAllByOrderByLibelleAsc();

    /** Verrou d'écriture : deux interventions terminées en même temps ne peuvent pas retirer la même dernière pièce. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Piece p where p.reference = :reference")
    Optional<Piece> verrouiller(@Param("reference") String reference);
}
