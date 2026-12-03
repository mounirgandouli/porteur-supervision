package tn.tukhnanutha.interventions.web;

import tn.tukhnanutha.interventions.dto.InterventionDto;
import tn.tukhnanutha.interventions.kafka.PublicateurInterventions;
import tn.tukhnanutha.interventions.referentiel.Referentiels;
import tn.tukhnanutha.interventions.referentiel.ServiceIndisponibleException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Faux en mémoire des dépendances externes (services Utilisateurs, Alertes, Commandes ; Kafka). */
final class Faux {

    private Faux() {
    }

    static class Refs implements Referentiels {
        final Map<String, FicheParc> porteurs = new ConcurrentHashMap<>();
        final List<Technicien> techniciens = new CopyOnWriteArrayList<>();
        final Map<Long, AlerteLiee> alertes = new ConcurrentHashMap<>();
        final Map<Long, CommandeLiee> commandes = new ConcurrentHashMap<>();
        volatile String dernierJeton;
        volatile boolean indisponible;

        @Override
        public Optional<FicheParc> porteur(String code, String jeton) {
            dernierJeton = jeton;
            return Optional.ofNullable(porteurs.get(code));
        }

        @Override
        public List<Technicien> techniciens(String jeton) {
            dernierJeton = jeton;
            if (indisponible) {
                throw new ServiceIndisponibleException("Service Utilisateurs injoignable", null);
            }
            return List.copyOf(techniciens);
        }

        @Override
        public Optional<AlerteLiee> alerte(Long id, String jeton) {
            dernierJeton = jeton;
            return Optional.ofNullable(alertes.get(id));
        }

        @Override
        public Optional<CommandeLiee> commande(Long id, String jeton) {
            dernierJeton = jeton;
            return Optional.ofNullable(commandes.get(id));
        }

        void vider() {
            porteurs.clear();
            techniciens.clear();
            alertes.clear();
            commandes.clear();
            dernierJeton = null;
            indisponible = false;
        }
    }

    /** Topic Kafka « interventions ». */
    static class Publicateur implements PublicateurInterventions {
        final List<InterventionDto> publiees = new CopyOnWriteArrayList<>();

        @Override
        public void publier(InterventionDto intervention) {
            publiees.add(intervention);
        }

        List<String> statuts(Long id) {
            return publiees.stream().filter(i -> i.id().equals(id)).map(i -> i.statut().name()).toList();
        }
    }
}
