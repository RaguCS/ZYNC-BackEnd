package com.zync.authservice.grpc;

import com.zync.common.metrics.grpc.MetricsClientInterceptor;
import com.zync.common.tracing.grpc.TraceClientInterceptor;
import com.zync.proto.user.CreateUserRequest;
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

import java.util.concurrent.TimeUnit;

/**
 * gRPC client for calling UserService from AuthService.
 *
 * Used during registration: after auth record is created,
 * this client calls UserService.CreateUser to create the user profile.
 *
 * Protected by Resilience4j:
 *   - Circuit breaker: "user-service-cb" — opens after 50% failure in 10-call window
 *   - Retry: "grpc-retry" — 3 attempts with exponential backoff (200ms × 2^n)
 *
 * Fallback: return null (registration succeeds without profile; profile created lazily on first login)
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
     * Create a user profile in UserService.
     * Called during registration after the auth record is persisted.
     *
     * @return the created UserProfile, or null if the call fails / circuit is open
     */
    @CircuitBreaker(name = "user-service-cb", fallbackMethod = "createUserProfileFallback")
    @Retry(name = "grpc-retry")
    public UserProfile createUserProfile(String userId, String email,
                                         String username, String displayName) {
        CreateUserRequest request = CreateUserRequest.newBuilder()
                .setId(userId)
                .setEmail(email)
                .setUsername(username)
                .setDisplayName(displayName != null ? displayName : username)
                .build();

        UserProfile profile = blockingStub
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .createUser(request);

        log.info("Created user profile in UserService via gRPC: {}", userId);
        return profile;
    }

    /**
     * Fallback when User Service is down or circuit is open.
     * Registration succeeds — profile will be created lazily on first login.
     */
    @SuppressWarnings("unused")
    private UserProfile createUserProfileFallback(String userId, String email,
                                                   String username, String displayName,
                                                   Throwable t) {
        log.warn("Circuit breaker fallback for createUserProfile({}): {} — {}",
                userId, t.getClass().getSimpleName(), t.getMessage());
        return null;
    }
}
