package tn.tukhnanutha.commandes.depot;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.commandes.domaine.Commande;
import tn.tukhnanutha.commandes.domaine.StatutCommande;

import java.util.Collection;
import java.util.List;

public interface CommandeRepository extends JpaRepository<Commande, Long> {

    List<Commande> findByPorteurCodeOrderByCreeLeDescIdDesc(String porteurCode, Pageable page);

    List<Commande> findAllByOrderByCreeLeDescIdDesc(Pageable page);

    long countByStatut(StatutCommande statut);

    List<Commande> findByStatutIn(Collection<StatutCommande> statuts);
}
