package com.zync.gateway.filter;

import com.zync.gateway.config.GatewayFeatureFlags;
import com.zync.gateway.security.GatewayJwtParser;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Global gateway filter — validates JWT on protected routes.
 *
 * On success: injects downstream headers so services never re-parse the JWT.
 *   X-User-ID, X-User-Role, X-User-Tier, X-Device-ID
 *
 * On failure: returns 401 JSON error immediately.
 *
 * When {@code zync.features.auth.jwt-validation=false}, this filter is a passthrough —
 * injects {@code X-User-ID=dev-user} and {@code X-User-Role=USER} for all requests.
 *
 * Public paths (auth/register, auth/login, etc.) always skip validation.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthGlobalFilter.class);

    private final GatewayJwtParser jwtParser;
    private final GatewayFeatureFlags featureFlags;

    /** Paths that don't require JWT authentication. */
    private static final Set<String> PUBLIC_PREFIXES = Set.of(
            "/auth/register",
            "/auth/login",
            "/auth/refresh",
            "/auth/verify",
            "/auth/forgot-password",
            "/auth/reset-password",
            "/ws",
            "/actuator/health",
            "/actuator/info",
            "/eureka"
    );

    @Override
    public int getOrder() {
        return -1;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();

        // Feature flag: JWT disabled -> passthrough with dev-user headers
        if (!featureFlags.getAuth().isJwtValidation()) {
            log.debug("JWT validation DISABLED (feature flag) — injecting dev-user for {}", path);
            ServerHttpRequest devRequest = exchange.getRequest().mutate()
                    .header("X-User-ID", "dev-user")
                    .header("X-User-Role", "USER")
                    .header("X-User-Tier", "FREE")
                    .header("X-Username", "dev-user")
                    .header("X-Device-ID", "dev-device")
                    .build();
            return chain.filter(exchange.mutate().request(devRequest).build());
        }

        // Skip public paths
        if (isPublicPath(path)) {
            return chain.filter(exchange);
        }

        // Extract Authorization header
        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return unauthorized(exchange, "Missing or invalid Authorization header");
        }

        String token = authHeader.substring(7);
        Claims claims = jwtParser.tryParse(token);

        if (claims == null) {
            return unauthorized(exchange, "Invalid or expired token");
        }

        // Extract claims
        String userId = claims.getSubject();
        String role = claims.get("role", String.class);
        String tier = claims.get("tier", String.class);
        String username = claims.get("username", String.class);
        String deviceId = claims.get("did", String.class);

        if (role == null) role = "USER";
        if (tier == null) tier = "FREE";

        log.debug("JWT valid — userId={} role={} tier={}", userId, role, tier);

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .header("X-User-ID", userId)
                .header("X-User-Role", role)
                .header("X-User-Tier", tier)
                .header("X-Username", username != null ? username : "")
                .header("X-Device-ID", deviceId != null ? deviceId : "")
                .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    private boolean isPublicPath(String path) {
        for (String prefix : PUBLIC_PREFIXES) {
            if (path.startsWith(prefix)) return true;
        }
        return false;
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        String body = """
                {"success":false,"error":{"code":"UNAUTHORIZED","message":"%s"},"meta":{"version":"v1"}}
                """.formatted(message).trim();

        DataBuffer buffer = response.bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
