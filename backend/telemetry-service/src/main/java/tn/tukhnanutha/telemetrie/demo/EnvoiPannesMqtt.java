package tn.tukhnanutha.telemetrie.demo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.telemetrie.mqtt.AbonneMqtt;
import tn.tukhnanutha.telemetrie.mqtt.MqttProperties;

/** Publie sur « simulateur/pannes » avec le client MQTT déjà connecté pour la télémétrie. */
@Component
@ConditionalOnProperty(name = {"mqtt.enabled", "demo.enabled"}, havingValue = "true", matchIfMissing = true)
public class EnvoiPannesMqtt implements EnvoiPannes {

    private final AbonneMqtt mqtt;
    private final ObjectMapper objectMapper;
    private final String topic;

    public EnvoiPannesMqtt(AbonneMqtt mqtt, ObjectMapper objectMapper, MqttProperties proprietes) {
        this.mqtt = mqtt;
        this.objectMapper = objectMapper;
        this.topic = proprietes.topicPannes();
    }

    @Override
    public void envoyer(CommandePanne commande) {
        try {
            mqtt.publier(topic, objectMapper.writeValueAsString(commande));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sérialisation impossible de la commande", e);
        } catch (IllegalStateException e) {
            throw new SimulateurInjoignableException(e);
        }
    }
}
