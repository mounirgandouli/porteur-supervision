package tn.tukhnanutha.incidents.depot;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.tukhnanutha.incidents.domaine.NotificationCourriel;
import tn.tukhnanutha.incidents.domaine.StatutNotification;

import java.util.List;

public interface NotificationCourrielRepository extends JpaRepository<NotificationCourriel, Long> {

    List<NotificationCourriel> findByStatutOrderByIdAsc(StatutNotification statut);

    List<NotificationCourriel> findByIncidentIdOrderByIdAsc(Long incidentId);
}
