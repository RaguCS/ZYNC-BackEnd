package com.zync.chatservice.config;

import com.zync.common.tracing.websocket.WebSocketTraceInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * WebSocket Configuration — Endpoint #40
 *
 * Configures STOMP over WebSocket at GET /ws?ticket=wst_xxx
 *
 * Subscription destinations (Endpoints #41, #43, #44):
 *   #41 — /topic/conversation.{convId}       → All conversation events
 *   #43 — /user/queue/notifications           → Private notifications
 *   #44 — /user/queue/errors                  → Client error feedback
 *
 * Application destinations (Endpoint #42):
 *   #42 — /app/conversation.{convId}/typing   → Typing indicator (SEND)
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final WebSocketTraceInterceptor webSocketTraceInterceptor;
    private final WebSocketAuthInterceptor webSocketAuthInterceptor;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // Enable simple broker for subscription destinations
        // #41 — /topic/conversation.{convId}
        // #43 — /user/queue/notifications
        // #44 — /user/queue/errors
        registry.enableSimpleBroker("/topic", "/queue");

        // Set prefix for messages from clients → @MessageMapping
        // #42 — /app/conversation.{convId}/typing
        registry.setApplicationDestinationPrefixes("/app");

        // User-specific destinations (#43, #44)
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // #40 — GET /ws?ticket=wst_xxx (Upgrade: websocket)
        // Ticket is validated before STOMP handshake via HandshakeInterceptor
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*");
        // SockJS fallback
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }

    /**
     * Register interceptors on the inbound STOMP channel.
     * Auth interceptor runs first (sets Principal), then trace interceptor (sets MDC).
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(webSocketAuthInterceptor, webSocketTraceInterceptor);
    }
}

