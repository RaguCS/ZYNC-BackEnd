package com.zync.common.metrics.grpc;

import io.grpc.*;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

/**
 * gRPC client interceptor that records call duration and outcome for every outbound gRPC call.
 *
 * Metric: {@code grpc.client.duration} (Timer)
 * Tags:
 *   - {@code calling_service} — the service making the call (e.g., zync-auth-service)
 *   - {@code grpc_service}    — the target gRPC service (e.g., UserService)
 *   - {@code grpc_method}     — the RPC method (e.g., CreateUser)
 *   - {@code status}          — gRPC status code (OK, UNAVAILABLE, DEADLINE_EXCEEDED, …)
 *
 * Applied to all gRPC clients by adding it to their ManagedChannelBuilder.intercept() chain
 * alongside TraceClientInterceptor.
 */
@Component
@ConditionalOnClass(MeterRegistry.class)
public class MetricsClientInterceptor implements ClientInterceptor {

    private final MeterRegistry registry;

    @Value("${spring.application.name:unknown-service}")
    private String callingService;

    public MetricsClientInterceptor(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public <Req, Resp> ClientCall<Req, Resp> interceptCall(
            MethodDescriptor<Req, Resp> method, CallOptions callOptions, Channel next) {

        Timer.Sample sample = Timer.start(registry);

        // FullMethodName format: "com.zync.proto.user.UserService/CreateUser"
        String fullName = method.getFullMethodName();
        int slash = fullName.lastIndexOf('/');
        String grpcService = slash > 0 ? fullName.substring(0, slash) : fullName;
        String grpcMethod  = slash > 0 ? fullName.substring(slash + 1) : fullName;

        // Strip the package prefix — keep only the simple service name
        int dot = grpcService.lastIndexOf('.');
        if (dot >= 0) grpcService = grpcService.substring(dot + 1);

        final String finalGrpcService = grpcService;
        final String finalGrpcMethod  = grpcMethod;

        return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, callOptions)) {
            @Override
            public void start(Listener<Resp> responseListener, Metadata headers) {
                super.start(
                    new ForwardingClientCallListener.SimpleForwardingClientCallListener<>(responseListener) {
                        @Override
                        public void onClose(Status status, Metadata trailers) {
                            sample.stop(Timer.builder("grpc.client.duration")
                                .description("gRPC outbound call duration")
                                .tag("calling_service", callingService)
                                .tag("grpc_service",    finalGrpcService)
                                .tag("grpc_method",     finalGrpcMethod)
                                .tag("status",          status.getCode().name())
                                .register(registry));
                            super.onClose(status, trailers);
                        }
                    },
                    headers);
            }
        };
    }
}
