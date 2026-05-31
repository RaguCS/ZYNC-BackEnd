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

/**
 * Rejects HTTP requests whose Content-Length exceeds the configured max.
 * Controlled by {@code zync.features.security.request-size-limit-enabled}
 * and {@code zync.features.security.max-request-body-bytes}.
 */
@Component
@Order(-1)
@RequiredArgsConstructor
public class RequestSizeLimitFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(RequestSizeLimitFilter.class);

    private final FeatureFlags featureFlags;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        FeatureFlags.Security sec = featureFlags.getSecurity();
        if (!sec.isRequestSizeLimitEnabled()) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpReq = (HttpServletRequest) request;
        long contentLength = httpReq.getContentLengthLong();

        if (contentLength > sec.getMaxRequestBodyBytes()) {
            HttpServletResponse httpRes = (HttpServletResponse) response;
            httpRes.setStatus(413);
            httpRes.setContentType("application/json");
            httpRes.getWriter().write(
                    "{\"success\":false,\"error\":{\"code\":\"PAYLOAD_TOO_LARGE\",\"message\":\"Request body exceeds maximum allowed size of "
                            + (sec.getMaxRequestBodyBytes() / 1_048_576) + "MB\"}}");

            if (sec.isAuditLoggingEnabled()) {
                log.warn("SECURITY: Rejected oversized request — path={}, size={} bytes, ip={}",
                        httpReq.getRequestURI(), contentLength, getClientIp(httpReq));
            }
            return;
        }

        chain.doFilter(request, response);
    }

    private String getClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

