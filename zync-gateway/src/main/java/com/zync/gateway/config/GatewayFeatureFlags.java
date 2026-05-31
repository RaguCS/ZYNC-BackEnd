package com.zync.gateway.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Gateway-specific feature flags. Reads the same {@code zync.features.*} properties
 * as other services, but lives in the Gateway module (which doesn't import zync-common).
 * <p>
 * Mirrors a subset of {@code com.zync.common.config.FeatureFlags} relevant to the Gateway.
 */
@Component
@ConfigurationProperties(prefix = "zync.features")
@Getter
@Setter
public class GatewayFeatureFlags {

    private Auth auth = new Auth();
    private Tracing tracing = new Tracing();
    private Resilience resilience = new Resilience();

    @Getter @Setter
    public static class Auth {
        /** true = JWT required on protected endpoints; false = bypass */
        private boolean jwtValidation = true;
    }

    @Getter @Setter
    public static class Tracing {
        /** Master switch for trace generation/propagation */
        private boolean enabled = true;
        /** Log per-request entry/exit lines */
        private boolean logRequests = true;
    }

    @Getter @Setter
    public static class Resilience {
        /** true = rate limiting active; false = all requests pass through */
        private boolean rateLimiting = true;
    }
}

