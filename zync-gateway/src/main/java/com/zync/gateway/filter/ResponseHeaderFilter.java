package com.zync.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Attaches standard response headers to every outbound response.
 * Runs LAST (highest order) so it decorates the final response.
 */
@Component
public class ResponseHeaderFilter implements GlobalFilter, Ordered {

    @Override
    public int getOrder() {
        // Run after all other filters
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        exchange.getResponse().getHeaders().set("X-Powered-By", "ZYNC Gateway");
        exchange.getResponse().getHeaders().set("Cache-Control", "no-store");
        // X-API-Version and traceparent are already set by TraceGlobalFilter
        return chain.filter(exchange);
    }
}

