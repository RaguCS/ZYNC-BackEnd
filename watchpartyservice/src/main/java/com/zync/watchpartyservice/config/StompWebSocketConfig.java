package com.zync.watchpartyservice.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class StompWebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Gateway route: Path=/ws/party/** (lb:ws://ZYNC-WATCHPARTY-SERVICE)
        registry.addEndpoint("/ws/party")
            .setAllowedOriginPatterns("*")
            .withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // In-memory broker for topic (broadcast) and user (per-user) destinations
        registry.enableSimpleBroker("/topic", "/user");
        // Client sends to /app/party/{id}/play|pause|seek
        registry.setApplicationDestinationPrefixes("/app");
        // /user/{userId}/queue/party for kicked/error events
        registry.setUserDestinationPrefix("/user");
    }
}
