package tn.tukhnanutha.telemetrie.diffusion;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.telemetrie.service.RegistreAlertesService;

/**
 * Suit les alertes actives (topic « alertes ») pour en déduire le statut DEGRADE.
 * Groupe à part, reprise aux offsets validés : les alertes actives sont conservées en base (table alerte_active),
 * il n'y a pas à relire tout l'historique au démarrage.
 */
@Component
@ConditionalOnProperty(prefix = "supervision.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneAlertes {

    private static final Logger log = LoggerFactory.getLogger(AbonneAlertes.class);

    private final RegistreAlertesService registre;
    private final ObjectMapper objectMapper;

    public AbonneAlertes(RegistreAlertesService registre, ObjectMapper objectMapper) {
        this.registre = registre;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${supervision.kafka.topic-alertes}", groupId = "telemetry-service-alertes")
    public void recevoir(String charge) {
        try {
            EvenementAlerteRecu evenement = objectMapper.readValue(charge, EvenementAlerteRecu.class);
            tn.tukhnanutha.telemetrie.service.ReessaiOptimiste.executer(() -> registre.appliquer(evenement));
        } catch (Exception e) {
            // Un message illisible ne doit pas bloquer la suite du topic.
            log.warn("Alerte ignorée : {}", e.getMessage());
        }
    }
}
