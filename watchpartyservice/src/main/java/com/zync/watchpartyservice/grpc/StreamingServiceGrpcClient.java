package com.zync.watchpartyservice.grpc;

import com.zync.common.metrics.grpc.MetricsClientInterceptor;
import com.zync.common.tracing.grpc.TraceClientInterceptor;
import com.zync.proto.streaming.IssuePartyTokenRequest;
import com.zync.proto.streaming.StreamTokenResponse;
import com.zync.proto.streaming.StreamingServiceGrpc;
import com.zync.proto.streaming.GetMovieManifestRequest;
import com.zync.proto.streaming.ManifestResponse;
import com.zync.watchpartyservice.dto.response.PartyStreamTokenResponse;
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

import java.util.concurrent.TimeUnit;

/**
 * gRPC client for Streaming Service (port 9084).
 *
 * Used for:
 *   - IssuePartyToken: obtain a short-lived stream token for a party member.
 *   - GetMovieManifest: resolve the DASH manifest URL for a movie.
 *
 * Protected by Resilience4j:
 *   - Circuit breaker: "streaming-service-cb"
 *   - Retry: "streaming-service-retry"
 *
 * Fallback: returns null so callers throw SERVICE_UNAVAILABLE to the client.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StreamingServiceGrpcClient {

    private final TraceClientInterceptor traceClientInterceptor;
    private final MetricsClientInterceptor metricsClientInterceptor;

    @Value("${streaming.grpc.host:localhost}")
    private String streamingServiceHost;

    @Value("${streaming.grpc.port:9084}")
    private int streamingServicePort;

    private ManagedChannel channel;
    private StreamingServiceGrpc.StreamingServiceBlockingStub blockingStub;

    @PostConstruct
    public void init() {
        channel = ManagedChannelBuilder
            .forAddress(streamingServiceHost, streamingServicePort)
            .usePlaintext()
            .intercept(traceClientInterceptor, metricsClientInterceptor)
            .build();
        blockingStub = StreamingServiceGrpc.newBlockingStub(channel);
        log.info("StreamingService gRPC client connected to {}:{}", streamingServiceHost, streamingServicePort);
    }

    @PreDestroy
    public void shutdown() {
        if (channel != null && !channel.isShutdown()) {
            channel.shutdown();
            try { channel.awaitTermination(5, TimeUnit.SECONDS); }
            catch (InterruptedException e) { channel.shutdownNow(); Thread.currentThread().interrupt(); }
        }
    }

    @CircuitBreaker(name = "streaming-service-cb", fallbackMethod = "issuePartyTokenFallback")
    @Retry(name = "streaming-service-retry")
    public PartyStreamTokenResponse issuePartyToken(
            String userId, String movieId, String partyId, String tier) {

        IssuePartyTokenRequest request = IssuePartyTokenRequest.newBuilder()
            .setUserId(userId)
            .setMovieId(movieId)
            .setPartyId(partyId)
            .setTier(tier != null ? tier : "FREE")
            .build();

        StreamTokenResponse response = blockingStub
            .withDeadlineAfter(5, TimeUnit.SECONDS)
            .issuePartyToken(request);

        return PartyStreamTokenResponse.builder()
            .streamToken(response.getStreamToken())
            .manifestUrl(response.getManifestUrl())
            .expiresIn(response.getExpiresIn())
            .partyId(partyId)
            .movieId(movieId)
            .build();
    }

    @CircuitBreaker(name = "streaming-service-cb", fallbackMethod = "getManifestUrlFallback")
    @Retry(name = "streaming-service-retry")
    public String getManifestUrl(String movieId) {
        GetMovieManifestRequest request = GetMovieManifestRequest.newBuilder()
            .setMovieId(movieId)
            .build();

        ManifestResponse response = blockingStub
            .withDeadlineAfter(5, TimeUnit.SECONDS)
            .getMovieManifest(request);

        return response.getManifestUrl();
    }

    @SuppressWarnings("unused")
    private PartyStreamTokenResponse issuePartyTokenFallback(
            String userId, String movieId, String partyId, String tier, Throwable t) {
        log.warn("Circuit breaker fallback for issuePartyToken(user={}, party={}): {}",
            userId, partyId, t.getMessage());
        return null;
    }

    @SuppressWarnings("unused")
    private String getManifestUrlFallback(String movieId, Throwable t) {
        log.warn("Circuit breaker fallback for getManifestUrl(movie={}): {}", movieId, t.getMessage());
        return null;
    }
}
