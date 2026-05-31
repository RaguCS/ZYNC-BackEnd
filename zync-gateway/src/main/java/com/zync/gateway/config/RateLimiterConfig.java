package com.zync.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/**
 * Rate limiter key resolvers for Redis-backed rate limiting.
 *
 * Two strategies:
 *   1. User-based (X-User-ID header, injected by JwtAuthGlobalFilter)
 *   2. IP-based fallback for unauthenticated requests
 */
@Configuration
public class RateLimiterConfig {

    /**
     * Primary key resolver — rate-limits by authenticated user ID.
     * Falls back to client IP if user is not authenticated (public endpoints).
     */
    @Bean
    public KeyResolver userOrIpKeyResolver() {
        return exchange -> {
            String userId = exchange.getRequest().getHeaders().getFirst("X-User-ID");
            if (userId != null && !userId.isBlank()) {
                return Mono.just("rl:user:" + userId);
            }
            // Fallback to client IP
            String ip = exchange.getRequest().getRemoteAddress() != null
                    ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                    : "unknown";
            return Mono.just("rl:ip:" + ip);
        };
    }
}

