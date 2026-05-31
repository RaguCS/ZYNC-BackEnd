package com.zync.chatservice.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks active STOMP WebSocket connections via Spring application events.
 *
 * Metric: {@code chat.websocket.active_connections} (Gauge)
 *   — current number of connected STOMP clients on Chat Service
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatWebSocketMetrics {

    private final MeterRegistry registry;
    private final AtomicInteger activeConnections = new AtomicInteger(0);

    @PostConstruct
    public void registerGauge() {
        Gauge.builder("chat.websocket.active_connections", activeConnections, AtomicInteger::get)
            .description("Number of active STOMP WebSocket connections on Chat Service")
            .register(registry);
    }

    @EventListener
    public void onConnect(SessionConnectedEvent event) {
        int count = activeConnections.incrementAndGet();
        log.debug("WebSocket connected — active={}", count);
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        int count = activeConnections.decrementAndGet();
        log.debug("WebSocket disconnected — active={}", count);
    }
}
