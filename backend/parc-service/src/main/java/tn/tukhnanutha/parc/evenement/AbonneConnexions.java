package tn.tukhnanutha.parc.evenement;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.parc.service.ParcService;

/**
 * Écoute le topic « parc » pour les PREMIERE_CONNEXION émises par le service Télémétrie.
 * Les autres événements (les nôtres) sont ignorés.
 */
@Component
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneConnexions {

    private static final Logger log = LoggerFactory.getLogger(AbonneConnexions.class);

    private final ParcService service;
    private final ObjectMapper objectMapper;

    public AbonneConnexions(ParcService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${parc.kafka.topic}")
    public void recevoir(String charge) {
        try {
            EvenementParc evenement = objectMapper.readValue(charge, EvenementParc.class);
            if (evenement.type() == TypeEvenementParc.PREMIERE_CONNEXION) {
                service.enregistrerPremiereConnexion(evenement.porteurCode(), evenement.horodatage());
            }
        } catch (Exception e) {
            // Un message illisible ne doit pas bloquer la consommation du topic.
            log.warn("Événement du parc ignoré : {}", e.getMessage());
        }
    }
}
