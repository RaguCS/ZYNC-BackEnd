package com.zync.gateway.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Prints active feature flags on Gateway startup.
 */
@Component
@RequiredArgsConstructor
public class GatewayFeatureFlagLogger {

    private static final Logger log = LoggerFactory.getLogger(GatewayFeatureFlagLogger.class);
    private final GatewayFeatureFlags flags;

    @PostConstruct
    public void logActiveFlags() {
        log.info("=== ZYNC Gateway Feature Flags ===");
        log.info("  auth.jwt-validation  : {}", flags.getAuth().isJwtValidation() ? "ON" : "OFF");
        log.info("  tracing.enabled      : {}", flags.getTracing().isEnabled() ? "ON" : "OFF");
        log.info("  tracing.log-requests : {}", flags.getTracing().isLogRequests() ? "ON" : "OFF");
        log.info("  resilience.rate-limit: {}", flags.getResilience().isRateLimiting() ? "ON" : "OFF");
        log.info("==================================");
    }
}

