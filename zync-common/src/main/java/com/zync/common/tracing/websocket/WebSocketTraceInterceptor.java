package com.zync.common.tracing.websocket;

import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.TraceContext;
import com.zync.common.tracing.TraceContextHolder;
import com.zync.common.tracing.TraceIdGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * STOMP WebSocket channel interceptor for trace propagation.
 * Provides equivalent trace context for STOMP messages that don't go through TracingFilter.
 * Only loaded when spring-messaging is on the classpath.
 * <p>
 * When {@code zync.features.tracing.websocket-propagation=false}, this interceptor is a passthrough.
 */
@Component
@ConditionalOnClass(name = "org.springframework.messaging.support.ChannelInterceptor")
public class WebSocketTraceInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(WebSocketTraceInterceptor.class);

    @Value("${spring.application.name:unknown-service}")
    private String serviceName;

    private final FeatureFlags featureFlags;

    public WebSocketTraceInterceptor(FeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        // Feature flag: WebSocket trace propagation disabled -> passthrough
        if (!featureFlags.isTracingEnabled() || !featureFlags.getTracing().isWebsocketPropagation()) {
            return message;
        }

        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) return message;

        StompCommand command = accessor.getCommand();
        if (command != StompCommand.CONNECT
                && command != StompCommand.SEND
                && command != StompCommand.SUBSCRIBE) {
            return message;
        }

        String traceparent = accessor.getFirstNativeHeader("traceparent");
        String requestId = accessor.getFirstNativeHeader("X-Request-ID");
        if (requestId == null || requestId.isBlank()) requestId = TraceIdGenerator.generateRequestId();

        TraceContext ctx;
        if (traceparent != null && !traceparent.isBlank()) {
            ctx = TraceContext.fromTraceparent(traceparent, requestId, "ws-client");
            if (ctx == null) ctx = createRootContext(requestId);
        } else {
            ctx = createRootContext(requestId);
        }

        TraceContextHolder.set(ctx);
        MDC.put("traceId",       ctx.getTraceId());
        MDC.put("spanId",        ctx.getSpanId());
        MDC.put("parentSpanId",  ctx.getParentSpanId() != null ? ctx.getParentSpanId() : "root");
        MDC.put("requestId",     ctx.getRequestId());
        MDC.put("service",       serviceName);
        MDC.put("sourceService", "ws-client");

        String destination = accessor.getDestination();
        log.info("-> WS {} dest={}", command, destination != null ? destination : "n/a");

        return message;
    }

    @Override
    public void afterSendCompletion(Message<?> message, MessageChannel channel, boolean sent, Exception ex) {
        MDC.clear();
        TraceContextHolder.clear();
    }

    private TraceContext createRootContext(String requestId) {
        return TraceContext.builder()
                .traceId(TraceIdGenerator.generateTraceId())
                .spanId(TraceIdGenerator.generateSpanId())
                .parentSpanId(null)
                .requestId(requestId)
                .sourceService("ws-client")
                .sampled(true)
                .build();
    }
}
