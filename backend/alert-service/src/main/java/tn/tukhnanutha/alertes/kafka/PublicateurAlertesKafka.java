package tn.tukhnanutha.alertes.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.alertes.AlertesProperties;
import tn.tukhnanutha.alertes.dto.EvenementAlerte;

/**
 * Publie en JSON sur le topic « alertes » ({"type": "NOUVELLE" | "MISE_A_JOUR", "alerte": {...}}),
 * avec le code du Porteur comme clé : les événements d'un même Porteur restent dans l'ordre.
 */
@Component
@ConditionalOnProperty(prefix = "alertes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurAlertesKafka implements PublicateurAlertes {

    private static final Logger log = LoggerFactory.getLogger(PublicateurAlertesKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String topic;

    public PublicateurAlertesKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                   AlertesProperties proprietes) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.topic = proprietes.kafka().topicAlertes();
    }

    @Override
    public void publier(EvenementAlerte evenement) {
        var alerte = evenement.alerte();
        try {
            kafka.send(topic, alerte.porteurCode(), objectMapper.writeValueAsString(evenement))
                    .whenComplete((resultat, erreur) -> {
                        if (erreur != null) {
                            log.error("Alerte {} ({}) non publiée : {}", alerte.id(), evenement.type(), erreur.getMessage());
                        }
                    });
        } catch (JsonProcessingException e) {
            log.error("Sérialisation impossible de l'alerte {}", alerte.id(), e);
        } catch (RuntimeException e) {
            log.error("Alerte {} ({}) non publiée : {}", alerte.id(), evenement.type(), e.getMessage());
        }
    }
}
