package com.zync.gateway.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

/**
 * Registers the /fallback endpoint used by circuit breaker routes.
 */
@Configuration
@RequiredArgsConstructor
public class FallbackRouteConfig {

    private final CircuitBreakerFallbackHandler fallbackHandler;

    @Bean
    public RouterFunction<ServerResponse> fallbackRoute() {
        return RouterFunctions.route()
                .GET("/fallback", fallbackHandler)
                .POST("/fallback", fallbackHandler)
                .PUT("/fallback", fallbackHandler)
                .PATCH("/fallback", fallbackHandler)
                .DELETE("/fallback", fallbackHandler)
                .build();
    }
}

