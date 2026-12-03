package tn.tukhnanutha.incidents.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import tn.tukhnanutha.incidents.IncidentsProperties;

/**
 * STOMP sur WebSocket natif (sans SockJS). Le frontend se connecte à /ws/incidents?access_token=... (jeton Keycloak
 * vérifié par Spring Security à la poignée de main, l'utilisateur devient le « principal » de la session) et s'abonne
 * à /user/queue/incidents : chacun ne reçoit que les incidents de son périmètre, jamais de diffusion générale.
 * Broker en mémoire : suffisant pour une instance ; à remplacer par un relais si le service est répliqué.
 */
@Configuration
@EnableWebSocketMessageBroker
public class ConfigWebSocket implements WebSocketMessageBrokerConfigurer {

    private final IncidentsProperties proprietes;

    public ConfigWebSocket(IncidentsProperties proprietes) {
        this.proprietes = proprietes;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/incidents")
                .setAllowedOriginPatterns(proprietes.originesAutorisees().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }
}
