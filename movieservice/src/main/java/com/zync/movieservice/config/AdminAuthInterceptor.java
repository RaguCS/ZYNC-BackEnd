package com.zync.movieservice.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Guards all /admin/** routes — requires X-User-Role: ADMIN header.
 * Injected by Gateway's JwtAuthGlobalFilter after JWT validation.
 * In dev (jwt-validation=false), pass X-User-Role: ADMIN header manually.
 */
@Component
public class AdminAuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String role = request.getHeader("X-User-Role");
        if (!"ADMIN".equalsIgnoreCase(role)) {
            response.setStatus(403);
            response.setContentType("application/json");
            response.getWriter().write(
                "{\"success\":false,\"error\":{\"code\":\"FORBIDDEN\",\"message\":\"Admin access required\"}}"
            );
            return false;
        }
        return true;
    }
}
