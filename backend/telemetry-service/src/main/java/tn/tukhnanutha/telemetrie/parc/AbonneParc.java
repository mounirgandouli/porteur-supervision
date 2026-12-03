package tn.tukhnanutha.telemetrie.parc;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.AbstractConsumerSeekAware;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.telemetrie.service.RegistreParcService;

import java.util.Map;

/**
 * Tient à jour le registre local des Porteurs à partir du topic « parc ».
 * Le topic est relu depuis le début à chaque démarrage : chaque événement porte la fiche complète,
 * donc rejouer l'historique reconstruit toujours le bon état, même après une perte de la base.
 */
@Component
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonneParc extends AbstractConsumerSeekAware {

    private static final Logger log = LoggerFactory.getLogger(AbonneParc.class);

    private final RegistreParcService registre;
    private final ObjectMapper objectMapper;

    public AbonneParc(RegistreParcService registre, ObjectMapper objectMapper) {
        this.registre = registre;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        super.onPartitionsAssigned(assignments, callback);
        callback.seekToBeginning(assignments.keySet());
        log.info("Relecture du topic parc depuis le début ({} partition(s))", assignments.size());
    }

    @KafkaListener(topics = "${parc.kafka.topic}")
    public void recevoir(String charge) {
        try {
            EvenementParc evenement = objectMapper.readValue(charge, EvenementParc.class);
            tn.tukhnanutha.telemetrie.service.ReessaiOptimiste.executer(() -> registre.appliquer(evenement));
        } catch (Exception e) {
            // Un événement illisible ne doit pas bloquer la suite du topic.
            log.warn("Événement du parc ignoré : {}", e.getMessage());
        }
    }
}
