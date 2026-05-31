package com.zync.common.config;

import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/**
 * Header-based API versioning interceptor (shared across all services).
 *
 * Reads the {@code Accept-Version} header from every incoming request.
 * If absent, defaults to v1. If unsupported, returns 400.
 *
 * The resolved version is stored as a request attribute so controllers
 * can access it via {@code request.getAttribute("apiVersion")}.
 *
 * Each service registers this interceptor in its own {@code WebMvcConfig}
 * with the appropriate path patterns.
 */
@Component
public class ApiVersionInterceptor implements HandlerInterceptor {

    public static final String VERSION_HEADER = "Accept-Version";
    public static final String VERSION_ATTRIBUTE = "apiVersion";
    public static final String DEFAULT_VERSION = "v1";

    private static final Set<String> SUPPORTED_VERSIONS = Set.of("v1");

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        String version = request.getHeader(VERSION_HEADER);
        if (version == null || version.isBlank()) {
            version = DEFAULT_VERSION;
        }
        if (!SUPPORTED_VERSIONS.contains(version)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "Unsupported API version: " + version + ". Supported: " + SUPPORTED_VERSIONS);
        }
        request.setAttribute(VERSION_ATTRIBUTE, version);
        return true;
    }
}

