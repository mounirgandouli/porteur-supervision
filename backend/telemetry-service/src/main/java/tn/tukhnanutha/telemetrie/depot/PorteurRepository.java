package tn.tukhnanutha.telemetrie.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.telemetrie.domaine.Porteur;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.StatutPorteur;

import java.time.Instant;
import java.util.List;

public interface PorteurRepository extends JpaRepository<Porteur, String> {

    List<Porteur> findAllByOrderByCodeAsc();

    /** Porteurs supervisés : enregistrés, non retirés, et ayant déjà envoyé au moins une mesure. */
    List<Porteur> findByDerniereMesureAtIsNotNullAndStatutParcNotOrderByCodeAsc(StatutParc statutParc);

    List<Porteur> findByStatutNotAndDerniereMesureAtBefore(StatutPorteur statut, Instant limite);
}
