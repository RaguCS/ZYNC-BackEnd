package com.zync.chatservice.grpc;

import com.zync.common.metrics.grpc.MetricsClientInterceptor;
import com.zync.common.tracing.grpc.TraceClientInterceptor;
import com.zync.proto.user.GetUserRequest;
import com.zync.proto.user.GetUsersByIdsRequest;
import com.zync.proto.user.GetUsersByIdsResponse;
import com.zync.proto.user.UserProfile;
import com.zync.proto.user.UserServiceGrpc;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * gRPC client for calling UserService from ChatService.
 *
 * Used for:
 *   - GetUser: fetch sender profile for message responses
 *   - GetUsersByIds: batch lookup for conversation member lists
 *
 * Protected by Resilience4j:
 *   - Circuit breaker: "user-service-cb" — opens after 50% failure in 10-call window
 *   - Retry: "grpc-retry" — 3 attempts with exponential backoff (200ms × 2^n)
 *
 * Fallback strategy (per build plan):
 *   Return minimal profile from JWT claims (userId, role). Skip avatar/displayName.
 */
@Component
@RequiredArgsConstructor
public class UserServiceGrpcClient {

    private static final Logger log = LoggerFactory.getLogger(UserServiceGrpcClient.class);

    private final TraceClientInterceptor traceClientInterceptor;
    private final MetricsClientInterceptor metricsClientInterceptor;

    @Value("${grpc.client.user-service.host:localhost}")
    private String userServiceHost;

    @Value("${grpc.client.user-service.port:9082}")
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
            try {
                channel.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                channel.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Fetch a single user profile by ID.
     * Used for sender profile in message responses.
     *
     * @return UserProfile, or a minimal stub profile if User Service is down
     */
    @CircuitBreaker(name = "user-service-cb", fallbackMethod = "getUserFallback")
    @Retry(name = "grpc-retry")
    public UserProfile getUser(String userId) {
        GetUserRequest request = GetUserRequest.newBuilder()
                .setUserId(userId)
                .build();

        UserProfile profile = blockingStub
                .withDeadlineAfter(3, TimeUnit.SECONDS)
                .getUser(request);

        log.debug("Fetched user profile via gRPC: {}", userId);
        return profile;
    }

    /**
     * Batch fetch user profiles by IDs.
     * Used for conversation member lists.
     *
     * @return list of UserProfiles, or empty list if User Service is down
     */
    @CircuitBreaker(name = "user-service-cb", fallbackMethod = "getUsersByIdsFallback")
    @Retry(name = "grpc-retry")
    public List<UserProfile> getUsersByIds(List<String> userIds) {
        GetUsersByIdsRequest request = GetUsersByIdsRequest.newBuilder()
                .addAllUserIds(userIds)
                .build();

        GetUsersByIdsResponse response = blockingStub
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .getUsersByIds(request);

        log.debug("Fetched {} user profiles via gRPC batch", response.getUsersCount());
        return response.getUsersList();
    }

    // ── Fallbacks ──

    /**
     * Fallback for getUser: return minimal profile with just the userId.
     * Per build plan: "Return minimal profile from JWT claims (userId, role). Skip avatar/displayName."
     */
    @SuppressWarnings("unused")
    private UserProfile getUserFallback(String userId, Throwable t) {
        log.warn("Circuit breaker fallback for getUser({}): {} — {}",
                userId, t.getClass().getSimpleName(), t.getMessage());
        return UserProfile.newBuilder()
                .setId(userId)
                .setUsername("user_" + userId.substring(Math.max(0, userId.length() - 6)))
                .setDisplayName("Unknown User")
                .build();
    }

    /**
     * Fallback for getUsersByIds: return empty list.
     */
    @SuppressWarnings("unused")
    private List<UserProfile> getUsersByIdsFallback(List<String> userIds, Throwable t) {
        log.warn("Circuit breaker fallback for getUsersByIds({}): {} — {}",
                userIds.size(), t.getClass().getSimpleName(), t.getMessage());
        return Collections.emptyList();
    }
}

