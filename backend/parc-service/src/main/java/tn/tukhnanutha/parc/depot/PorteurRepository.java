package tn.tukhnanutha.parc.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.parc.domaine.Porteur;
import tn.tukhnanutha.parc.domaine.StatutParc;

import java.util.List;

public interface PorteurRepository extends JpaRepository<Porteur, String> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Porteur p where p.code = :code")
    java.util.Optional<Porteur> verrouiller(@org.springframework.data.repository.query.Param("code") String code);

    List<Porteur> findAllByOrderByCodeAsc();

    List<Porteur> findByStatutNotOrderByCodeAsc(StatutParc statut);

    @org.springframework.data.jpa.repository.Query("select p.code from Porteur p where p.statut <> :statut")
    List<String> codesSaufStatut(@org.springframework.data.repository.query.Param("statut") StatutParc statut);

    @org.springframework.data.jpa.repository.Query("select p.code from Porteur p where p.statut = :statut")
    List<String> codesParStatut(@org.springframework.data.repository.query.Param("statut") StatutParc statut);
}
