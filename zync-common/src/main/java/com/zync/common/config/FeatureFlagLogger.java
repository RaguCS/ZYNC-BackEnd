package com.zync.common.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Prints all active feature flags on service startup.
 * Makes it immediately obvious which features are ON/OFF when reading logs.
 */
@Component
@RequiredArgsConstructor
public class FeatureFlagLogger {

    private static final Logger log = LoggerFactory.getLogger(FeatureFlagLogger.class);

    private final FeatureFlags flags;

    @Value("${spring.application.name:unknown}")
    private String serviceName;

    @PostConstruct
    public void logActiveFlags() {
        log.info("╔══════════════════════════════════════════════════════════════╗");
        log.info("║  ZYNC Feature Flags — {}",    pad(serviceName));
        log.info("╠══════════════════════════════════════════════════════════════╣");
        log.info("║  Database                                                   ║");
        log.info("║    use-real-db          : {}", pad(flags.getDatabase().isUseRealDb()));
        log.info("║    cassandra-enabled    : {}", pad(flags.getDatabase().isCassandraEnabled()));
        log.info("║  Authentication                                             ║");
        log.info("║    jwt-validation       : {}", pad(flags.getAuth().isJwtValidation()));
        log.info("║    otp-verification     : {}", pad(flags.getAuth().isOtpVerification()));
        log.info("║  Tracing                                                    ║");
        log.info("║    enabled              : {}", pad(flags.getTracing().isEnabled()));
        log.info("║    grpc-propagation     : {}", pad(flags.getTracing().isGrpcPropagation()));
        log.info("║    kafka-propagation    : {}", pad(flags.getTracing().isKafkaPropagation()));
        log.info("║    websocket-propagation: {}", pad(flags.getTracing().isWebsocketPropagation()));
        log.info("║    log-requests         : {}", pad(flags.getTracing().isLogRequests()));
        log.info("║  Resilience                                                 ║");
        log.info("║    circuit-breaker      : {}", pad(flags.getResilience().isCircuitBreaker()));
        log.info("║    retry                : {}", pad(flags.getResilience().isRetry()));
        log.info("║    rate-limiting        : {}", pad(flags.getResilience().isRateLimiting()));
        log.info("║  Kafka                                                      ║");
        log.info("║    events-enabled       : {}", pad(flags.getKafka().isEventsEnabled()));
        log.info("║  Eureka                                                     ║");
        log.info("║    enabled              : {}", pad(flags.getEureka().isEnabled()));
        log.info("║  Security                                                    ║");
        log.info("║    headers-enabled      : {}", pad(flags.getSecurity().isHeadersEnabled()));
        log.info("║    request-size-limit   : {}", pad(flags.getSecurity().isRequestSizeLimitEnabled()));
        log.info("║    brute-force-protect  : {}", pad(flags.getSecurity().isBruteForceProtectionEnabled()));
        log.info("║    admin-ip-whitelist   : {}", pad(flags.getSecurity().isAdminIpWhitelistEnabled()));
        log.info("║    api-key-validation   : {}", pad(flags.getSecurity().isApiKeyValidationEnabled()));
        log.info("║    audit-logging        : {}", pad(flags.getSecurity().isAuditLoggingEnabled()));
        log.info("╚══════════════════════════════════════════════════════════════╝");
    }

    private String pad(boolean value) {
        String s = value ? "ON " : "OFF";
        return s + "                                            ║";
    }

    private String pad(String value) {
        return String.format("%-44s║", value);
    }
}

