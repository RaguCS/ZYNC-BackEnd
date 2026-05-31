package com.zync.common.security;

import com.zync.common.config.FeatureFlags;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;

/**
 * Rate-limits failed login attempts per IP address using Redis.
 * After N failures within the window, the IP is locked out for a configurable duration.
 * Controlled by {@code zync.features.security.brute-force-protection-enabled}.
 *
 * Only applies to POST /auth/login.
 */
@Component
@Order(2)
@RequiredArgsConstructor
@ConditionalOnClass(StringRedisTemplate.class)
public class BruteForceProtectionFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(BruteForceProtectionFilter.class);
    private static final String LOGIN_PATH = "/auth/login";
    private static final String REDIS_PREFIX = "security:login-fail:";
    private static final String LOCKOUT_PREFIX = "security:login-lockout:";

    private final FeatureFlags featureFlags;
    private final StringRedisTemplate redisTemplate;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;
        FeatureFlags.Security sec = featureFlags.getSecurity();

        if (!sec.isBruteForceProtectionEnabled()
                || !LOGIN_PATH.equals(httpReq.getRequestURI())
                || !"POST".equalsIgnoreCase(httpReq.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        String clientIp = getClientIp(httpReq);
        String lockoutKey = LOCKOUT_PREFIX + clientIp;

        // Check if IP is currently locked out
        try {
            Boolean locked = redisTemplate.hasKey(lockoutKey);
            if (Boolean.TRUE.equals(locked)) {
                HttpServletResponse httpRes = (HttpServletResponse) response;
                httpRes.setStatus(429);
                httpRes.setContentType("application/json");
                httpRes.getWriter().write(
                        "{\"success\":false,\"error\":{\"code\":\"TOO_MANY_ATTEMPTS\",\"message\":\"Too many failed login attempts. Try again in "
                                + sec.getLoginLockoutSeconds() / 60 + " minutes.\"}}");

                if (sec.isAuditLoggingEnabled()) {
                    log.warn("SECURITY: Login blocked — IP {} is locked out", clientIp);
                }
                return;
            }
        } catch (Exception e) {
            // Redis down — degrade gracefully, allow the request
        }

        // Wrap response to detect login failure (401 status)
        StatusCapturingResponse wrappedResponse = new StatusCapturingResponse((HttpServletResponse) response);
        chain.doFilter(request, wrappedResponse);

        // After the login attempt, check if it failed
        if (wrappedResponse.getStatus() == 401 || wrappedResponse.getStatus() == 403) {
            recordFailedAttempt(clientIp, sec);
        } else if (wrappedResponse.getStatus() == 200) {
            // Successful login — clear the failure counter
            clearFailedAttempts(clientIp);
        }
    }

    private void recordFailedAttempt(String clientIp, FeatureFlags.Security sec) {
        try {
            String failKey = REDIS_PREFIX + clientIp;
            Long attempts = redisTemplate.opsForValue().increment(failKey);
            // Set TTL on first increment
            if (attempts != null && attempts == 1) {
                redisTemplate.expire(failKey, Duration.ofSeconds(sec.getLoginLockoutSeconds()));
            }

            if (attempts != null && attempts >= sec.getMaxFailedLoginAttempts()) {
                // Lock out the IP
                redisTemplate.opsForValue().set(
                        LOCKOUT_PREFIX + clientIp, "locked",
                        Duration.ofSeconds(sec.getLoginLockoutSeconds()));
                redisTemplate.delete(failKey);

                if (sec.isAuditLoggingEnabled()) {
                    log.error("SECURITY: IP {} locked out after {} failed login attempts",
                            clientIp, attempts);
                }
            } else if (sec.isAuditLoggingEnabled()) {
                log.warn("SECURITY: Failed login attempt #{} from IP {}", attempts, clientIp);
            }
        } catch (Exception e) {
            // Redis failure — degrade gracefully
        }
    }

    private void clearFailedAttempts(String clientIp) {
        try {
            redisTemplate.delete(REDIS_PREFIX + clientIp);
        } catch (Exception ignored) {
        }
    }

    private String getClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * Wrapper that captures the HTTP status code after the filter chain runs.
     */
    private static class StatusCapturingResponse extends jakarta.servlet.http.HttpServletResponseWrapper {
        private int httpStatus = 200;

        public StatusCapturingResponse(HttpServletResponse response) {
            super(response);
        }

        @Override
        public void setStatus(int sc) {
            this.httpStatus = sc;
            super.setStatus(sc);
        }

        @Override
        public void sendError(int sc) throws IOException {
            this.httpStatus = sc;
            super.sendError(sc);
        }

        @Override
        public void sendError(int sc, String msg) throws IOException {
            this.httpStatus = sc;
            super.sendError(sc, msg);
        }

        @Override
        public int getStatus() {
            return httpStatus;
        }
    }
}

