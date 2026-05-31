package com.zync.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * ZYNC API Gateway — single entry point for all client requests.
 *
 * Filter chain (order):
 *   1. CorsWebFilter         — preflight OPTIONS handling
 *   2. TraceGlobalFilter     — generate/inject W3C traceparent
 *   3. JwtAuthGatewayFilter  — validate JWT, inject X-User-ID/Role headers
 *   4. RequestRateLimiter    — Redis sliding window (IP + user)
 *   5. Route                 — load-balance to target via Eureka
 *   6. CircuitBreaker        — Resilience4j per-route
 *   7. ResponseHeaderFilter  — attach X-Request-ID, X-API-Version
 *
 * Port: 8080
 * Dashboard: /actuator/gateway/routes
 */
@SpringBootApplication
@EnableDiscoveryClient
public class ZyncGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZyncGatewayApplication.class, args);
    }
}

