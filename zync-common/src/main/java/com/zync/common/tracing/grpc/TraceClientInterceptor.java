package com.zync.common.tracing.grpc;

import com.zync.common.config.FeatureFlags;
import com.zync.common.tracing.TraceContext;
import com.zync.common.tracing.TraceContextHolder;
import com.zync.common.tracing.TraceIdGenerator;
import io.grpc.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * gRPC client interceptor — injects W3C traceparent into outgoing gRPC metadata.
 * Used on every outbound gRPC call so the downstream service receives the trace context.
 * <p>
 * When {@code zync.features.tracing.grpc-propagation=false}, this interceptor is a passthrough
 * (no trace headers injected into gRPC metadata).
 */
@Component
public class TraceClientInterceptor implements ClientInterceptor {
    private static final Metadata.Key<String> KEY_TRACEPARENT = Metadata.Key.of("traceparent", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> KEY_REQUEST_ID = Metadata.Key.of("x-request-id", Metadata.ASCII_STRING_MARSHALLER);
    private static final Metadata.Key<String> KEY_SOURCE_SERVICE = Metadata.Key.of("x-source-service", Metadata.ASCII_STRING_MARSHALLER);

    @Value("${spring.application.name:unknown-service}")
    private String serviceName;

    private final FeatureFlags featureFlags;

    public TraceClientInterceptor(FeatureFlags featureFlags) {
        this.featureFlags = featureFlags;
    }

    @Override
    public <Req, Resp> ClientCall<Req, Resp> interceptCall(MethodDescriptor<Req, Resp> method, CallOptions callOptions, Channel next) {
        return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, callOptions)) {
            @Override
            public void start(Listener<Resp> responseListener, Metadata headers) {
                // Feature flag: gRPC trace propagation disabled -> skip injection
                if (featureFlags.isTracingEnabled() && featureFlags.getTracing().isGrpcPropagation()) {
                    TraceContext currentCtx = TraceContextHolder.get();
                    if (currentCtx != null) {
                        TraceContext childCtx = TraceContext.builder()
                                .traceId(currentCtx.getTraceId())
                                .spanId(TraceIdGenerator.generateSpanId())
                                .parentSpanId(currentCtx.getSpanId())
                                .requestId(currentCtx.getRequestId())
                                .sourceService(serviceName)
                                .sampled(currentCtx.isSampled())
                                .build();
                        headers.put(KEY_TRACEPARENT, childCtx.toTraceparent());
                        headers.put(KEY_REQUEST_ID, childCtx.getRequestId());
                        headers.put(KEY_SOURCE_SERVICE, serviceName);
                    } else {
                        String traceId = TraceIdGenerator.generateTraceId();
                        String spanId = TraceIdGenerator.generateSpanId();
                        headers.put(KEY_TRACEPARENT, "00-" + traceId + "-" + spanId + "-01");
                        headers.put(KEY_REQUEST_ID, TraceIdGenerator.generateRequestId());
                        headers.put(KEY_SOURCE_SERVICE, serviceName);
                    }
                }
                super.start(responseListener, headers);
            }
        };
    }
}
