package com.zync.watchpartyservice.grpc;

import com.zync.common.metrics.grpc.MetricsClientInterceptor;
import com.zync.common.tracing.grpc.TraceClientInterceptor;
import com.zync.proto.user.UserServiceGrpc;
import com.zync.proto.user.ValidateMembersRequest;
import com.zync.proto.user.ValidateMembersResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * gRPC client for User Service (port 9082).
 *
 * Used for:
 *   - ValidateMembers: verify all invited users are ACTIVE before they join a party.
 *
 * Protected by Resilience4j:
 *   - Circuit breaker: "user-service-cb" — opens after 50% failure in 10-call window
 *   - Retry: "user-service-retry" — 3 attempts with exponential backoff
 *
 * Fallback: returns true (allow join) so a User Service outage doesn't block party access.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserServiceGrpcClient {

    private final TraceClientInterceptor traceClientInterceptor;
    private final MetricsClientInterceptor metricsClientInterceptor;

    @Value("${user.grpc.host:localhost}")
    private String userServiceHost;

    @Value("${user.grpc.port:9082}")
    private int userServicePort;

    private ManagedChannel channel;
    private UserServiceGrpc.UserServiceBlockingStub blockingStub;

    @PostConstruct
    public void init() {
        channel = ManagedChannelBuilder
            .forAddress(userServiceHost, userServicePort)
            .usePlaintext()
            .intercept(traceClientInterceptor, metricsClientInterceptor)
            .build();
        blockingStub = UserServiceGrpc.newBlockingStub(channel);
        log.info("UserService gRPC client connected to {}:{}", userServiceHost, userServicePort);
    }

    @PreDestroy
    public void shutdown() {
        if (channel != null && !channel.isShutdown()) {
            channel.shutdown();
            try { channel.awaitTermination(5, TimeUnit.SECONDS); }
            catch (InterruptedException e) { channel.shutdownNow(); Thread.currentThread().interrupt(); }
        }
    }

    @CircuitBreaker(name = "user-service-cb", fallbackMethod = "validateMembersFallback")
    @Retry(name = "user-service-retry")
    public boolean validateMembers(List<String> userIds) {
        ValidateMembersRequest request = ValidateMembersRequest.newBuilder()
            .addAllUserIds(userIds)
            .build();
        ValidateMembersResponse response = blockingStub
            .withDeadlineAfter(5, TimeUnit.SECONDS)
            .validateMembers(request);

        if (!response.getAllValid()) {
            log.warn("Invalid user IDs detected: {}", response.getInvalidIdsList());
        }
        return response.getAllValid();
    }

    @SuppressWarnings("unused")
    private boolean validateMembersFallback(List<String> userIds, Throwable t) {
        log.warn("Circuit breaker fallback for validateMembers({}): {} — allowing join",
            userIds, t.getMessage());
        return true;
    }
}
