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
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Restricts /admin/** endpoints to a whitelist of IP addresses.
 * Controlled by {@code zync.features.security.admin-ip-whitelist-enabled}
 * and {@code zync.features.security.admin-allowed-ips}.
 *
 * Default OFF — enable in production after configuring the allowed IPs.
 */
@Component
@Order(-2)
@RequiredArgsConstructor
public class AdminIpWhitelistFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(AdminIpWhitelistFilter.class);

    private final FeatureFlags featureFlags;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;
        FeatureFlags.Security sec = featureFlags.getSecurity();

        if (!sec.isAdminIpWhitelistEnabled() || !httpReq.getRequestURI().startsWith("/admin")) {
            chain.doFilter(request, response);
            return;
        }

        String clientIp = getClientIp(httpReq);
        Set<String> allowedIps = parseAllowedIps(sec.getAdminAllowedIps());

        if (!allowedIps.contains(clientIp)) {
            HttpServletResponse httpRes = (HttpServletResponse) response;
            httpRes.setStatus(403);
            httpRes.setContentType("application/json");
            httpRes.getWriter().write(
                    "{\"success\":false,\"error\":{\"code\":\"FORBIDDEN\",\"message\":\"Access denied from this IP address\"}}");

            if (sec.isAuditLoggingEnabled()) {
                log.error("SECURITY: Admin access DENIED — ip={}, path={}", clientIp, httpReq.getRequestURI());
            }
            return;
        }

        chain.doFilter(request, response);
    }

    private Set<String> parseAllowedIps(String csv) {
        if (csv == null || csv.isBlank()) return Set.of("127.0.0.1");
        return Stream.of(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    private String getClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}

