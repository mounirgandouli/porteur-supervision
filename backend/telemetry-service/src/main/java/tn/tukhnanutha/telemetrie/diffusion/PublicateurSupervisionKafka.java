package tn.tukhnanutha.telemetrie.diffusion;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Publie en JSON, avec le code du Porteur comme clé (ordre garanti par Porteur). */
@Component
@ConditionalOnProperty(prefix = "supervision.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PublicateurSupervisionKafka implements PublicateurSupervision {

    private static final Logger log = LoggerFactory.getLogger(PublicateurSupervisionKafka.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final DiffusionKafkaProperties proprietes;

    public PublicateurSupervisionKafka(KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                       DiffusionKafkaProperties proprietes) {
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.proprietes = proprietes;
    }

    @Override
    public void publierMesure(MesureDiffusee mesure) {
        envoyer(proprietes.topicMesures(), mesure.porteurCode(), mesure);
    }

    @Override
    public void publierStatut(ChangementStatut changement) {
        envoyer(proprietes.topicStatuts(), changement.porteurCode(), changement);
    }

    private void envoyer(String topic, String cle, Object contenu) {
        try {
            kafka.send(topic, cle, objectMapper.writeValueAsString(contenu)).whenComplete((resultat, erreur) -> {
                if (erreur != null) {
                    log.warn("Publication sur {} impossible pour {} : {}", topic, cle, erreur.getMessage());
                }
            });
        } catch (JsonProcessingException e) {
            log.error("Sérialisation impossible pour {} sur {}", cle, topic, e);
        } catch (RuntimeException e) {
            log.warn("Publication sur {} impossible pour {} : {}", topic, cle, e.getMessage());
        }
    }
}
