package com.zync.common.config;

import com.zync.common.tracing.grpc.TraceServerInterceptor;
import io.grpc.ServerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared gRPC server configuration (used by any service that runs a gRPC server).
 *
 * Registers the {@link TraceServerInterceptor} so trace context is extracted
 * from incoming gRPC metadata and attached to the MDC for logging.
 */
@Configuration
public class GrpcServerConfig {

    @Bean
    public ServerInterceptor grpcTraceServerInterceptor(TraceServerInterceptor interceptor) {
        return interceptor;
    }
}

