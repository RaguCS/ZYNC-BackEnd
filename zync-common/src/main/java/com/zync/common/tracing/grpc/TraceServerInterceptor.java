package com.zync.common.tracing.grpc;

import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.TraceContext;
import com.zync.common.tracing.TraceContextHolder;
import com.zync.common.tracing.TraceIdGenerator;
import io.grpc.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * gRPC server interceptor — extracts W3C traceparent from incoming gRPC metadata,
 * creates a child span, and populates MDC for structured logging.
 * <p>
 * When {@code zync.features.tracing.grpc-propagation=false}, this interceptor is a passthrough
 * (no trace context extracted, no MDC populated).
 */
@Component
public class TraceServerInterceptor implements ServerInterceptor {
    private static final Logger log = LoggerFactory.getLogger(TraceServerInterceptor.class);
    private static final Metadata.Key<String> KEY_TRACEPARENT = Metadata.Key.of("traceparent", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> KEY_REQUEST_ID = Metadata.Key.of("x-request-id", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> KEY_SOURCE_SERVICE = Metadata.Key.of("x-source-service", Metadata.ASCII_STRING_MARSHALLER);

    @Value("${spring.application.name:unknown-service}")
    private String serviceName;

    private final FeatureFlags featureFlags;

    public TraceServerInterceptor(FeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    @Override
    public <Req, Resp> ServerCall.Listener<Req> interceptCall(ServerCall<Req, Resp> call, Metadata headers, ServerCallHandler<Req, Resp> next) {
        // Feature flag: gRPC trace propagation disabled -> passthrough
        if (!featureFlags.isTracingEnabled() || !featureFlags.getTracing().isGrpcPropagation()) {
            return next.startCall(call, headers);
        }

        String traceparent = headers.get(KEY_TRACEPARENT);
        String requestId = headers.get(KEY_REQUEST_ID);
        String sourceService = headers.get(KEY_SOURCE_SERVICE);
        if (requestId == null) requestId = TraceIdGenerator.generateRequestId();
        if (sourceService == null) sourceService = "unknown";

        TraceContext ctx = traceparent != null
                ? TraceContext.fromTraceparent(traceparent, requestId, sourceService)
                : null;
        if (ctx == null) {
            ctx = TraceContext.builder()
                    .traceId(TraceIdGenerator.generateTraceId())
                    .spanId(TraceIdGenerator.generateSpanId())
                    .parentSpanId(null)
                    .requestId(requestId)
                    .sourceService(sourceService)
                    .sampled(true)
                    .build();
        }

        TraceContextHolder.set(ctx);
        MDC.put("traceId", ctx.getTraceId());
        MDC.put("spanId", ctx.getSpanId());
        MDC.put("parentSpanId", ctx.getParentSpanId() != null ? ctx.getParentSpanId() : "root");
        MDC.put("requestId", ctx.getRequestId());
        MDC.put("service", serviceName);
        MDC.put("sourceService", ctx.getSourceService());

        String methodName = call.getMethodDescriptor().getFullMethodName();
        log.info("-> gRPC {} from={}", methodName, sourceService);

        ServerCall.Listener<Req> listener = next.startCall(call, headers);
        return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(listener) {
            @Override
            public void onComplete() {
                try { super.onComplete(); }
                finally { log.info("<- gRPC {} completed", methodName); MDC.clear(); TraceContextHolder.clear(); }
            }
            @Override
            public void onCancel() {
                try { super.onCancel(); }
                finally { log.info("<- gRPC {} cancelled", methodName); MDC.clear(); TraceContextHolder.clear(); }
            }
        };
    }
}
