package com.zync.common.security;

import com.zync.common.config.FeatureFlags;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Adds security response headers to every HTTP response.
 * Controlled by {@code zync.features.security.headers-enabled}.
 */
@Component
@Order(0)
@RequiredArgsConstructor
public class SecurityHeadersFilter implements Filter {

    private final FeatureFlags featureFlags;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        if (!featureFlags.getSecurity().isHeadersEnabled()) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletResponse httpRes = (HttpServletResponse) response;

        // Prevent MIME type sniffing
        httpRes.setHeader("X-Content-Type-Options", "nosniff");

        // Prevent clickjacking
        httpRes.setHeader("X-Frame-Options", "DENY");

        // XSS protection (legacy browsers)
        httpRes.setHeader("X-XSS-Protection", "1; mode=block");

        // Don't expose referrer to external sites
        httpRes.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");

        // Prevent caching of sensitive responses (APIs)
        httpRes.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        httpRes.setHeader("Pragma", "no-cache");

        // Content Security Policy for API responses
        httpRes.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");

        // Strict Transport Security (only meaningful behind HTTPS in prod)
        httpRes.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");

        // Don't leak server technology
        httpRes.setHeader("X-Powered-By", "");
        httpRes.setHeader("Server", "");

        // Permissions Policy — disable unnecessary browser features
        httpRes.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");

        chain.doFilter(request, response);
    }
}

