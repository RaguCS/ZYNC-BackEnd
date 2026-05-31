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

/**
 * JWT authentication filter shared by all ZYNC services.
 * <p>
 * Allows public paths through without authentication.
 * For protected paths, extracts the user ID from the JWT and sets it
 * as a request attribute ({@code userId}).
 * <p>
 * When {@code zync.features.auth.jwt-validation=false}, this filter becomes a
 * passthrough — sets {@code userId} to {@code "dev-user"} and lets all requests through.
 * <p>
 * Services can override the public paths by defining their own
 * JwtAuthFilter bean (the one with higher specificity wins in Spring).
 */
@Component
@Order(1)
@RequiredArgsConstructor
public class JwtAuthFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);

    private final JwtUtil jwtUtil;
    private final FeatureFlags featureFlags;

    /** Default user ID injected when JWT validation is disabled. */
    private static final String DEV_USER_ID = "dev-user";

    /** Paths that don't require authentication.
     *  Includes /actuator/** so Prometheus can scrape metrics without a JWT —
     *  these endpoints carry no user data. In prod, restrict by source IP at
     *  the network layer (Nginx / VPC SG), not via JWT. */
    private static final Set<String> PUBLIC_PATHS = Set.of(
            "/auth/register", "/auth/login", "/auth/refresh",
            "/auth/verify", "/auth/forgot-password", "/auth/reset-password",
            "/actuator/"
    );

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;
        String path = httpReq.getRequestURI();

        // ── Feature flag: JWT disabled → passthrough with dev user ──
        if (!featureFlags.isJwtEnabled()) {
            // Try to extract real userId from header (Gateway may have already parsed JWT)
            String headerUserId = httpReq.getHeader("X-User-ID");
            httpReq.setAttribute("userId", headerUserId != null ? headerUserId : DEV_USER_ID);
            chain.doFilter(request, response);
            return;
        }

        if (PUBLIC_PATHS.stream().anyMatch(path::startsWith)) {
            chain.doFilter(request, response);
            return;
        }

        String authorization = httpReq.getHeader("Authorization");
        String userId = jwtUtil.extractUserId(authorization);

        if (userId == null) {
            HttpServletResponse httpRes = (HttpServletResponse) response;
            httpRes.setStatus(401);
            httpRes.setContentType("application/json");
            httpRes.getWriter().write(
                    "{\"success\":false,\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"Authentication required\"}}");
            return;
        }

        httpReq.setAttribute("userId", userId);
        chain.doFilter(request, response);
    }
}

