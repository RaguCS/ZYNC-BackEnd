package com.zync.streamingservice.grpc;

import com.zync.common.tracing.grpc.TraceServerInterceptor;
import com.zync.proto.streaming.GetMovieManifestRequest;
import com.zync.proto.streaming.IssuePartyTokenRequest;
import com.zync.proto.streaming.ManifestResponse;
import com.zync.proto.streaming.StreamTokenResponse;
import com.zync.proto.streaming.StreamingServiceGrpc;
import com.zync.proto.streaming.ValidateStreamTokenRequest;
import com.zync.proto.streaming.ValidateStreamTokenResponse;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class StreamingGrpcServer {

    private static final Logger log = LoggerFactory.getLogger(StreamingGrpcServer.class);

    private final StreamingGrpcService streamingGrpcService;
    private final TraceServerInterceptor traceInterceptor;

    @Value("${grpc.server.port:9084}")
    private int port;

    private Server server;

    @PostConstruct
    public void start() throws IOException {
        server = ServerBuilder.forPort(port)
            .intercept(traceInterceptor)
            .addService(new StreamingServiceImpl())
            .build()
            .start();
        log.info("StreamingService gRPC server started on port {}", port);
    }

    @PreDestroy
    public void stop() {
        if (server != null) {
            server.shutdown();
            log.info("StreamingService gRPC server stopped");
        }
    }

    private class StreamingServiceImpl extends StreamingServiceGrpc.StreamingServiceImplBase {

        @Override
        public void issuePartyToken(IssuePartyTokenRequest request,
                                    StreamObserver<StreamTokenResponse> observer) {
            String userId   = request.getUserId();
            String movieId  = request.getMovieId();
            String partyId  = request.getPartyId();
            String tier     = request.getTier();

            if (userId.isBlank() || movieId.isBlank() || partyId.isBlank()) {
                observer.onError(Status.INVALID_ARGUMENT
                    .withDescription("user_id, movie_id, and party_id are required")
                    .asRuntimeException());
                return;
            }

            try {
                StreamTokenResponse response = streamingGrpcService.issuePartyToken(
                    userId, movieId, partyId, tier.isBlank() ? "FREE" : tier);
                observer.onNext(response);
                observer.onCompleted();
            } catch (Exception e) {
                log.error("issuePartyToken failed for user={} movie={} party={}: {}",
                    userId, movieId, partyId, e.getMessage());
                observer.onError(Status.INTERNAL
                    .withDescription("Failed to issue party token")
                    .asRuntimeException());
            }
        }

        @Override
        public void validateStreamToken(ValidateStreamTokenRequest request,
                                        StreamObserver<ValidateStreamTokenResponse> observer) {
            String token = request.getToken();
            if (token == null || token.isBlank()) {
                observer.onError(Status.INVALID_ARGUMENT
                    .withDescription("token is required")
                    .asRuntimeException());
                return;
            }

            ValidateStreamTokenResponse response = streamingGrpcService.validateToken(token);
            observer.onNext(response);
            observer.onCompleted();
        }

        @Override
        public void getMovieManifest(GetMovieManifestRequest request,
                                     StreamObserver<ManifestResponse> observer) {
            String movieId = request.getMovieId();
            if (movieId == null || movieId.isBlank()) {
                observer.onError(Status.INVALID_ARGUMENT
                    .withDescription("movie_id is required")
                    .asRuntimeException());
                return;
            }

            ManifestResponse response = streamingGrpcService.getMovieManifest(movieId);
            observer.onNext(response);
            observer.onCompleted();
        }
    }
}
