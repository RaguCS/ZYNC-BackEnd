package com.zync.common.tracing;

import com.zync.common.config.FeatureFlags;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * HTTP servlet filter that initializes trace context for every incoming request.
 * Reads W3C traceparent header if present, otherwise creates a root trace.
 * Sets MDC fields so every log line carries traceId, spanId, requestId.
 * <p>
 * Controlled by {@code zync.features.tracing.enabled} and
 * {@code zync.features.tracing.log-requests}.
 * When tracing is disabled, the filter becomes a passthrough (no MDC, no headers).
 */
@Component
@Order(0)
public class TracingFilter implements Filter {
    private static final Logger log = LoggerFactory.getLogger(TracingFilter.class);

    @Value("${spring.application.name:unknown-service}")
    private String serviceName;

    private final FeatureFlags featureFlags;

    public TracingFilter(FeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        // Feature flag: tracing disabled -> passthrough
        if (!featureFlags.isTracingEnabled()) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpReq = (HttpServletRequest) request;
        HttpServletResponse httpRes = (HttpServletResponse) response;
        long startTime = System.currentTimeMillis();

        String incomingTraceparent = httpReq.getHeader("traceparent");
        String requestId = httpReq.getHeader("X-Request-ID");
        String sourceService = httpReq.getHeader("X-Source-Service");
        if (requestId == null || requestId.isBlank()) requestId = TraceIdGenerator.generateRequestId();
        if (sourceService == null || sourceService.isBlank()) sourceService = "client";

        TraceContext ctx;
        if (incomingTraceparent != null && !incomingTraceparent.isBlank()) {
            ctx = TraceContext.fromTraceparent(incomingTraceparent, requestId, sourceService);
            if (ctx == null) ctx = createRootContext(requestId);
        } else {
            ctx = createRootContext(requestId);
        }

        TraceContextHolder.set(ctx);
        MDC.put("traceId", ctx.getTraceId());
        MDC.put("spanId", ctx.getSpanId());
        MDC.put("parentSpanId", ctx.getParentSpanId() != null ? ctx.getParentSpanId() : "root");
        MDC.put("requestId", ctx.getRequestId());
        MDC.put("service", serviceName);
        MDC.put("sourceService", ctx.getSourceService());

        String deviceId = httpReq.getHeader("X-Device-ID");
        if (deviceId != null) MDC.put("deviceId", deviceId);

        try {
            httpRes.setHeader("traceparent", ctx.toTraceparent());
            httpRes.setHeader("X-Request-ID", ctx.getRequestId());
            httpRes.setHeader("X-API-Version", "v1");
            httpRes.setHeader("X-Source-Service", serviceName);

            if (featureFlags.getTracing().isLogRequests()) {
                log.info("-> {} {} from={}", httpReq.getMethod(), httpReq.getRequestURI(), ctx.getSourceService());
            }

            chain.doFilter(request, response);
        } finally {
            long duration = System.currentTimeMillis() - startTime;
            MDC.put("durationMs", String.valueOf(duration));
            MDC.put("httpStatus", String.valueOf(httpRes.getStatus()));

            if (featureFlags.getTracing().isLogRequests()) {
                log.info("<- {} {} status={} duration={}ms", httpReq.getMethod(), httpReq.getRequestURI(), httpRes.getStatus(), duration);
            }

            MDC.clear();
            TraceContextHolder.clear();
        }
    }

    private TraceContext createRootContext(String requestId) {
        return TraceContext.builder()
                .traceId(TraceIdGenerator.generateTraceId())
                .spanId(TraceIdGenerator.generateSpanId())
                .parentSpanId(null)
                .requestId(requestId)
                .sourceService("client")
                .sampled(true)
                .build();
    }
}

