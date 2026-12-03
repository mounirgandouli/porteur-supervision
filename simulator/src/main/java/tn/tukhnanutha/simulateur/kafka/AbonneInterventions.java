package tn.tukhnanutha.simulateur.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.simulateur.MoteurSimulation;

/**
 * Fin des interventions (topic « interventions », BF7) : le technicien a réparé le Porteur sur site.
 * Seuls les nouveaux messages comptent (auto-offset-reset: latest) : rejouer d'anciennes interventions
 * réparerait à tort des pannes apparues depuis.
 */
@Component
@ConditionalOnProperty(prefix = "interventions.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneInterventions {

    private static final Logger log = LoggerFactory.getLogger(AbonneInterventions.class);

    private final MoteurSimulation moteur;
    private final ObjectMapper objectMapper;

    public AbonneInterventions(MoteurSimulation moteur, ObjectMapper objectMapper) {
        this.moteur = moteur;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${interventions.kafka.topic}", groupId = "simulator-interventions")
    public void recevoir(String charge) {
        try {
            InterventionRecue intervention = objectMapper.readValue(charge, InterventionRecue.class);
            if (intervention.estCorrectiveTerminee()
                    && !moteur.terminerIntervention(intervention.porteurCode(), intervention.id())) {
                log.warn("Intervention {} terminée sur {}, qui n'est pas simulé", intervention.id(), intervention.porteurCode());
            } else if (intervention.estEnergieTerminee()
                    && !moteur.terminerInterventionEnergie(intervention.porteurCode(), intervention.id())) {
                log.warn("Intervention {} terminée sur {}, qui n'est pas simulé", intervention.id(), intervention.porteurCode());
            }
        } catch (Exception e) {
            log.warn("Intervention illisible ignorée : {}", e.getMessage());
        }
    }
}
