package com.zync.gateway.filter;

import com.zync.gateway.config.GatewayFeatureFlags;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Global filter — generates or propagates W3C traceparent header.
 *
 * Runs FIRST (order -2) so every subsequent filter and downstream service
 * has traceId + requestId available.
 *
 * When {@code zync.features.tracing.enabled=false}, this filter is a passthrough
 * (no trace headers generated or injected).
 */
@Component
public class TraceGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(TraceGlobalFilter.class);

    private final GatewayFeatureFlags featureFlags;

    public TraceGlobalFilter(GatewayFeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    @Override
    public int getOrder() {
        return -2;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // Feature flag: tracing disabled -> passthrough
        if (!featureFlags.getTracing().isEnabled()) {
            return chain.filter(exchange);
        }

        long startTime = System.currentTimeMillis();

        // ── Extract or generate trace context ──
        String incomingTraceparent = exchange.getRequest().getHeaders().getFirst("traceparent");
        String requestId = exchange.getRequest().getHeaders().getFirst("X-Request-ID");

        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }

        String traceId;
        String spanId = generateSpanId();
        String traceparent;

        if (incomingTraceparent != null && isValidTraceparent(incomingTraceparent)) {
            // Propagate existing trace, create new span
            String[] parts = incomingTraceparent.split("-");
            traceId = parts[1];
            traceparent = "00-" + traceId + "-" + spanId + "-01";
        } else {
            // New root trace
            traceId = generateTraceId();
            traceparent = "00-" + traceId + "-" + spanId + "-01";
        }

        // ── Inject into downstream request ──
        final String finalRequestId = requestId;
        final String finalTraceId = traceId;

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .header("traceparent", traceparent)
                .header("X-Request-ID", requestId)
                .header("X-Trace-ID", traceId)
                .header("X-Source-Service", "zync-gateway")
                .build();

        ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();

        if (featureFlags.getTracing().isLogRequests()) {
            log.info("-> {} {} traceId={} requestId={}",
                    exchange.getRequest().getMethod(),
                    exchange.getRequest().getURI().getPath(),
                    traceId, requestId);
        }

        return chain.filter(mutatedExchange).then(Mono.fromRunnable(() -> {
            // ── Inject into client response ──
            ServerHttpResponse response = mutatedExchange.getResponse();
            response.getHeaders().set("traceparent", traceparent);
            response.getHeaders().set("X-Request-ID", finalRequestId);
            response.getHeaders().set("X-Trace-ID", finalTraceId);
            response.getHeaders().set("X-API-Version", "v1");

            if (featureFlags.getTracing().isLogRequests()) {
                long duration = System.currentTimeMillis() - startTime;
                log.info("<- {} {} status={} duration={}ms traceId={}",
                        exchange.getRequest().getMethod(),
                        exchange.getRequest().getURI().getPath(),
                        response.getStatusCode(),
                        duration,
                        finalTraceId);
            }
        }));
    }

    private boolean isValidTraceparent(String traceparent) {
        if (traceparent == null) return false;
        String[] parts = traceparent.split("-");
        return parts.length == 4 && parts[1].length() == 32 && parts[2].length() == 16;
    }

    private String generateTraceId() {
        long hi = ThreadLocalRandom.current().nextLong();
        long lo = ThreadLocalRandom.current().nextLong();
        return String.format("%016x%016x", hi, lo);
    }

    private String generateSpanId() {
        return String.format("%016x", ThreadLocalRandom.current().nextLong());
    }
}
