package com.zync.common.tracing;

import com.zync.common.config.FeatureFlags;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * AOP aspect that creates child spans for methods annotated with {@link Traced}.
 * Measures duration and logs completion/failure with trace context.
 * <p>
 * When {@code zync.features.tracing.enabled=false}, this aspect is a passthrough.
 */
@Aspect
@Component
public class TracedAspect {
    private static final Logger log = LoggerFactory.getLogger(TracedAspect.class);

    private final FeatureFlags featureFlags;

    public TracedAspect(FeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    @Around("@annotation(traced)")
    public Object traceMethod(ProceedingJoinPoint joinPoint, Traced traced) throws Throwable {
        // Feature flag: tracing disabled -> passthrough
        if (!featureFlags.isTracingEnabled()) {
            return joinPoint.proceed();
        }

        String operation = traced.value();
        if (operation == null || operation.isBlank()) {
            MethodSignature sig = (MethodSignature) joinPoint.getSignature();
            operation = sig.getDeclaringType().getSimpleName() + "." + sig.getName();
        }
        TraceContext parentCtx = TraceContextHolder.get();
        if (parentCtx == null) return joinPoint.proceed();

        TraceContext childCtx = TraceContext.builder()
                .traceId(parentCtx.getTraceId())
                .spanId(TraceIdGenerator.generateSpanId())
                .parentSpanId(parentCtx.getSpanId())
                .requestId(parentCtx.getRequestId())
                .sourceService(parentCtx.getSourceService())
                .sampled(parentCtx.isSampled())
                .build();
        TraceContextHolder.set(childCtx);

        String prevSpan = MDC.get("spanId");
        String prevParent = MDC.get("parentSpanId");
        String prevOp = MDC.get("operation");
        MDC.put("spanId", childCtx.getSpanId());
        MDC.put("parentSpanId", childCtx.getParentSpanId());
        MDC.put("operation", operation);

        long start = System.currentTimeMillis();
        try {
            Object result = joinPoint.proceed();
            long dur = System.currentTimeMillis() - start;
            MDC.put("durationMs", String.valueOf(dur));
            log.info("< {} completed ({}ms)", operation, dur);
            return result;
        } catch (Throwable ex) {
            long dur = System.currentTimeMillis() - start;
            log.error("< {} failed ({}ms): {}", operation, dur, ex.getMessage());
            throw ex;
        } finally {
            TraceContextHolder.set(parentCtx);
            if (prevSpan != null) MDC.put("spanId", prevSpan);
            if (prevParent != null) MDC.put("parentSpanId", prevParent);
            if (prevOp != null) MDC.put("operation", prevOp); else MDC.remove("operation");
            MDC.remove("durationMs");
        }
    }
}
