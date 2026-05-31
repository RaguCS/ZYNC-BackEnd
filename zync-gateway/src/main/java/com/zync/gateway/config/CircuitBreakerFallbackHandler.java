package com.zync.gateway.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.HandlerFunction;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;

/**
 * Circuit breaker fallback handler.
 * Returns 503 when a downstream service is unavailable (circuit open).
 */
@Component
public class CircuitBreakerFallbackHandler implements HandlerFunction<ServerResponse> {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerFallbackHandler.class);

    @Override
    public Mono<ServerResponse> handle(ServerRequest request) {
        String path = request.path();
        log.warn("Circuit breaker triggered for path={}", path);

        String body = """
                {"success":false,"error":{"code":"SERVICE_UNAVAILABLE","message":"Service temporarily unavailable. Please retry."},"meta":{"version":"v1"}}
                """.trim();

        return ServerResponse.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-API-Version", "v1")
                .bodyValue(body);
    }
}

