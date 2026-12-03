package tn.tukhnanutha.alertes.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import tn.tukhnanutha.alertes.AlertesProperties;

/**
 * STOMP sur WebSocket natif (sans SockJS). Le frontend se connecte à /ws?access_token=... (jeton Keycloak vérifié
 * par Spring Security à la poignée de main, l'utilisateur devient le « principal » de la session) et s'abonne
 * à /user/queue/alertes : chacun ne reçoit que les alertes qu'il a le droit de voir.
 * Broker en mémoire : suffisant pour une instance ; à remplacer par un relais (RabbitMQ…) si le service est répliqué.
 */
@Configuration
@EnableWebSocketMessageBroker
public class ConfigWebSocket implements WebSocketMessageBrokerConfigurer {

    private final AlertesProperties proprietes;

    public ConfigWebSocket(AlertesProperties proprietes) {
        this.proprietes = proprietes;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns(proprietes.originesAutorisees().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }
}
