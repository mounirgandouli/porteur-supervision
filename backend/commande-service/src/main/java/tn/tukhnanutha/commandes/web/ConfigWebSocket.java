package tn.tukhnanutha.commandes.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import tn.tukhnanutha.commandes.CommandesProperties;

/**
 * STOMP sur WebSocket natif : le frontend se connecte à /ws/commandes?access_token=... (la gateway route ce chemin
 * ici, et /ws vers le service Alertes) et s'abonne à /topic/commandes pour suivre les statuts en temps réel.
 * Broker en mémoire : suffisant pour une instance.
 */
@Configuration
@EnableWebSocketMessageBroker
public class ConfigWebSocket implements WebSocketMessageBrokerConfigurer {

    private final CommandesProperties proprietes;

    public ConfigWebSocket(CommandesProperties proprietes) {
        this.proprietes = proprietes;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/commandes")
                .setAllowedOriginPatterns(proprietes.originesAutorisees().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }
}
