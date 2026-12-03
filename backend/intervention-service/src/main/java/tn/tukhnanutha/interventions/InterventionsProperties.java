package tn.tukhnanutha.interventions;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import tn.tukhnanutha.interventions.domaine.DomaineControle;
import tn.tukhnanutha.interventions.domaine.SuiviEquipement;

import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * @param parcUrl         service Parc (statut d'un Porteur absent du registre construit depuis le topic « parc »)
 * @param utilisateursUrl service Utilisateurs (liste des techniciens, depuis Keycloak)
 * @param alertesUrl      service Alertes (alerte liée à l'intervention)
 * @param commandesUrl    service Commandes (commande échouée à l'origine de l'intervention)
 * @param equipements     domaines suivis et seuils de recommandation de remplacement
 * @param fuseau          fuseau des dates prévues des interventions (« aujourd'hui » pour la règle « pas dans le passé »)
 */
@ConfigurationProperties(prefix = "interventions")
public record InterventionsProperties(
        Kafka kafka,
        String parcUrl,
        String utilisateursUrl,
        String alertesUrl,
        String commandesUrl,
        List<String> originesAutorisees,
        @DefaultValue Equipements equipements,
        ZoneId fuseau
) {
    public InterventionsProperties {
        if (equipements == null) {
            equipements = new Equipements(null, null, null);
        }
        if (fuseau == null) {
            fuseau = ZoneId.of("Africa/Tunis");
        }
    }

    /**
     * @param seuilSignalements nombre de défauts depuis la dernière pose qui recommande un remplacement (défaut 3)
     * @param seuilReparations  nombre de « réparation nécessaire » qui le recommande (défaut 2)
     * @param domaines          domaines qu'on peut contrôler et inventorier (défaut : tous)
     */
    public record Equipements(Integer seuilSignalements, Integer seuilReparations, Set<DomaineControle> domaines) {
        public Equipements {
            seuilSignalements = seuilSignalements == null ? SuiviEquipement.Seuils.PAR_DEFAUT.signalements() : seuilSignalements;
            seuilReparations = seuilReparations == null ? SuiviEquipement.Seuils.PAR_DEFAUT.reparations() : seuilReparations;
            domaines = domaines == null || domaines.isEmpty() ? EnumSet.allOf(DomaineControle.class) : EnumSet.copyOf(domaines);
        }

        public SuiviEquipement.Seuils seuils() {
            return new SuiviEquipement.Seuils(seuilSignalements, seuilReparations);
        }
    }

    public record Kafka(boolean enabled, String topicParc, String topicInterventions) {
    }
}
