package com.zync.streamingservice.grpc;

import com.zync.common.metrics.grpc.MetricsClientInterceptor;
import com.zync.common.tracing.grpc.TraceClientInterceptor;
import com.zync.proto.movie.DashManifestResponse;
import com.zync.proto.movie.GetDashManifestRequest;
import com.zync.proto.movie.MovieServiceGrpc;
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
 * gRPC client for calling MovieService from StreamingService.
 *
 * Used for:
 *   - GetDashManifest: validate movie is ACTIVE, check premium flag,
 *     resolve manifest path, and get duration before issuing stream tokens.
 *
 * Protected by Resilience4j:
 *   - Circuit breaker: "movie-service-cb" — opens after 50% failure in 10-call window
 *   - Retry: "movie-service-retry" — 3 attempts with exponential backoff (200ms × 2^n)
 *
 * Fallback strategy: return null — callers degrade gracefully (proceed with local manifest URL,
 * skip premium/active validation). Streaming tokens are still issued to avoid blocking users
 * when Movie Service is temporarily unavailable.
 */
@Component
@RequiredArgsConstructor
public class MovieServiceGrpcClient {

    private static final Logger log = LoggerFactory.getLogger(MovieServiceGrpcClient.class);

    private final TraceClientInterceptor traceClientInterceptor;
    private final MetricsClientInterceptor metricsClientInterceptor;

    @Value("${movie.grpc.host:localhost}")
    private String movieServiceHost;

    @Value("${movie.grpc.port:9083}")
    private int movieServicePort;

    private ManagedChannel channel;
    private MovieServiceGrpc.MovieServiceBlockingStub blockingStub;

    @PostConstruct
    public void init() {
        channel = ManagedChannelBuilder
            .forAddress(movieServiceHost, movieServicePort)
            .usePlaintext()
            .intercept(traceClientInterceptor, metricsClientInterceptor)
            .build();
        blockingStub = MovieServiceGrpc.newBlockingStub(channel);
        log.info("MovieService gRPC client connected to {}:{}", movieServiceHost, movieServicePort);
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

    @CircuitBreaker(name = "movie-service-cb", fallbackMethod = "getDashManifestFallback")
    @Retry(name = "movie-service-retry")
    public DashManifestResponse getDashManifest(String movieId) {
        GetDashManifestRequest request = GetDashManifestRequest.newBuilder()
            .setMovieId(movieId)
            .build();
        DashManifestResponse response = blockingStub
            .withDeadlineAfter(5, TimeUnit.SECONDS)
            .getDashManifest(request);
        log.debug("Fetched dash manifest via gRPC: movie={} status={} premium={}",
            movieId, response.getStatus(), response.getIsPremium());
        return response;
    }

    @SuppressWarnings("unused")
    private DashManifestResponse getDashManifestFallback(String movieId, Throwable t) {
        log.warn("Circuit breaker fallback for getDashManifest({}): {} — {}",
            movieId, t.getClass().getSimpleName(), t.getMessage());
        return null;
    }
}
