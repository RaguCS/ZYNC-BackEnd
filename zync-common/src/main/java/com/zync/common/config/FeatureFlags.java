package com.zync.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Centralized feature flag configuration for all ZYNC services.
 * <p>
 * Binds to {@code zync.features.*} properties. Every feature defaults to {@code true}
 * (production mode). Override in service-specific {@code application.properties} or
 * via Spring profile ({@code application-dev.properties}) to disable features.
 * <p>
 * Reference file: {@code /zync-features.yml} (project root)
 *
 * <h3>Usage in code:</h3>
 * <pre>
 * {@literal @}Autowired
 * private FeatureFlags features;
 *
 * if (features.getAuth().isJwtValidation()) {
 *     // enforce JWT
 * }
 * </pre>
 *
 * <h3>Usage with {@literal @}ConditionalOnProperty:</h3>
 * <pre>
 * {@literal @}ConditionalOnProperty(name = "zync.features.tracing.enabled", havingValue = "true", matchIfMissing = true)
 * </pre>
 */
@Component
@ConfigurationProperties(prefix = "zync.features")
@Getter
@Setter
public class FeatureFlags {

    private Database database = new Database();
    private Auth auth = new Auth();
    private Tracing tracing = new Tracing();
    private Resilience resilience = new Resilience();
    private Kafka kafka = new Kafka();
    private Eureka eureka = new Eureka();
    private Streaming streaming = new Streaming();
    private Security security = new Security();

    // ── DATABASE ──

    @Getter
    @Setter
    public static class Database {
        /** true = Supabase PostgreSQL; false = H2 in-memory */
        private boolean useRealDb = true;
        /** true = Astra DB Cassandra for Chat; false = PostgreSQL only */
        private boolean cassandraEnabled = true;
    }

    // ── AUTHENTICATION ──

    @Getter
    @Setter
    public static class Auth {
        /** true = JWT required on protected endpoints; false = bypass (dev) */
        private boolean jwtValidation = true;
        /** true = OTP required after registration; false = auto-verify */
        private boolean otpVerification = true;
    }

    // ── TRACING ──

    @Getter
    @Setter
    public static class Tracing {
        /** Master switch for all tracing */
        private boolean enabled = true;
        /** Propagate trace context in gRPC metadata */
        private boolean grpcPropagation = true;
        /** Propagate trace context in Kafka record headers */
        private boolean kafkaPropagation = true;
        /** Propagate trace context in WebSocket STOMP frames */
        private boolean websocketPropagation = true;
        /** Log HTTP request entry/exit lines */
        private boolean logRequests = true;
    }

    // ── RESILIENCE ──

    @Getter
    @Setter
    public static class Resilience {
        /** true = circuit breaker active; false = never trips */
        private boolean circuitBreaker = true;
        /** true = retry failed gRPC calls; false = single attempt */
        private boolean retry = true;
        /** true = Redis rate limiting at Gateway; false = no limits */
        private boolean rateLimiting = true;
    }

    // ── KAFKA ──

    @Getter
    @Setter
    public static class Kafka {
        /** true = publish events to Kafka; false = silent no-op */
        private boolean eventsEnabled = true;
    }

    // ── SERVICE DISCOVERY ──

    @Getter
    @Setter
    public static class Eureka {
        /** true = register with Eureka; false = direct URLs */
        private boolean enabled = true;
    }

    // ── STREAMING ──

    @Getter
    @Setter
    public static class Streaming {
        /**
         * true  = automatically start FFmpeg transcoding when MOVIE_ADDED Kafka event arrives.
         * false = transcoding must be triggered manually via POST /admin/stream/{movieId}/transcode.
         * Default OFF — turn on only when FFmpeg is installed and ~/zync-media/ is set up.
         */
        private boolean autoTranscode = false;
    }

    // ── SECURITY ──

    @Getter
    @Setter
    public static class Security {
        /** true = add security response headers (X-Content-Type-Options, X-Frame-Options, etc.) */
        private boolean headersEnabled = true;
        /** true = enforce max request body size */
        private boolean requestSizeLimitEnabled = true;
        /** Maximum request body size in bytes (default 10MB) */
        private long maxRequestBodyBytes = 10_485_760;
        /** true = rate-limit failed login attempts per IP */
        private boolean bruteForceProtectionEnabled = true;
        /** Max failed login attempts before lockout */
        private int maxFailedLoginAttempts = 5;
        /** Lockout duration in seconds after exceeding max attempts */
        private int loginLockoutSeconds = 900;
        /** true = restrict /admin/** to allowed IPs only */
        private boolean adminIpWhitelistEnabled = false;
        /** Comma-separated list of allowed IPs for admin endpoints */
        private String adminAllowedIps = "127.0.0.1,::1";
        /** true = require X-Api-Key header for inter-service HTTP calls */
        private boolean apiKeyValidationEnabled = false;
        /** Shared API key for inter-service communication */
        private String internalApiKey = "zync-internal-key-change-in-prod";
        /** true = log suspicious requests (large payloads, repeated failures, blocked IPs) */
        private boolean auditLoggingEnabled = true;
    }

    // ── CONVENIENCE METHODS ──

    /** Quick check: is JWT authentication enforced? */
    public boolean isJwtEnabled() {
        return auth.isJwtValidation();
    }

    /** Quick check: is tracing active? */
    public boolean isTracingEnabled() {
        return tracing.isEnabled();
    }

    /** Quick check: is circuit breaker active? */
    public boolean isCircuitBreakerEnabled() {
        return resilience.isCircuitBreaker();
    }

    /** Quick check: are Kafka events being published? */
    public boolean isKafkaEnabled() {
        return kafka.isEventsEnabled();
    }

    /** Quick check: are security headers enabled? */
    public boolean isSecurityHeadersEnabled() {
        return security.isHeadersEnabled();
    }

    /** Quick check: is brute force protection active? */
    public boolean isBruteForceProtectionEnabled() {
        return security.isBruteForceProtectionEnabled();
    }
}
